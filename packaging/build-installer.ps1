<#
.SYNOPSIS
    Builds the LEAKLENS installer for Windows.

.DESCRIPTION
    1. Runs the tests and builds the .jar with Maven.
    2. Lets jpackage add a Java runtime, so users do not need Java.
    3. Packs everything into one installer.

    Needs JDK 21 (JAVA_HOME), Maven 3.9 and the WiX 3.14 toolset.
    The result is target\installer\LEAKLENS-<version>.exe.

.EXAMPLE
    .\packaging\build-installer.ps1 -WixFolder C:\tools\wix314
#>
param(
    # Folder with candle.exe and light.exe. Not needed if they are on PATH.
    [string] $WixFolder = '',
    # Full path of mvn.cmd. Not needed if it is on PATH.
    [string] $Maven = 'mvn',
    # Skips the tests, for example if they have just passed.
    [switch] $SkipTests,
    # Also accepts a version that ends in -SNAPSHOT. Only for trying it on a test computer, because
    # the result replaces an installed release with the same or a lower number.
    [switch] $Development
)

$ErrorActionPreference = 'Stop'
$project = Split-Path $PSScriptRoot -Parent

function Invoke-Checked([string] $Program, [string[]] $Arguments) {
    & $Program @Arguments
    if ($LASTEXITCODE -ne 0) {
        throw "$Program failed with exit code $LASTEXITCODE."
    }
}

<#
    jpackage creates no rule that removes the folder "Programs" around the program's own folder,
    and WiX then refuses to build the installer. This adds the rule to jpackage's template, which
    comes from the JDK, so it always fits its version. Windows only removes the folder if it is
    empty, so other programs in it are safe.
#>
function New-InstallerTemplate([string] $Target) {
    $extracted = Join-Path $Target 'jdk'
    Invoke-Checked (Join-Path $env:JAVA_HOME 'bin\jimage.exe') @('extract', '--dir', $extracted,
        '--include', 'regex:.*/jpackage/internal/resources/main\.wxs',
        (Join-Path $env:JAVA_HOME 'lib\modules'))
    $template = Get-ChildItem $extracted -Recurse -Filter main.wxs | Select-Object -First 1
    $text = [IO.File]::ReadAllText($template.FullName)
    # jpackage derives this name from the path, so it is the same in every build.
    $programs = 'dir3b50371ef2d03bb0b1971278ecbab3a3'
    $directory = '<Directory Id="TARGETDIR" Name="SourceDir"/>'
    $component = @"
    <DirectoryRef Id="$programs">
      <Component Id="RemoveProgramsFolder" Guid="5d0c5a5e-2a4c-4c0e-8f35-0f3c1d8a7b64" Win64="yes">
        <RegistryValue Root="HKCU" Key="Software\LEAKLENS\Installer" Name="ProgramsFolder"
            Type="integer" Value="1" KeyPath="yes"/>
        <RemoveFolder Id="RemoveProgramsFolder" On="uninstall"/>
      </Component>
    </DirectoryRef>
"@
    $reference = '<ComponentGroupRef Id="Files"/>'
    if (-not $text.Contains($directory) -or -not $text.Contains($reference)) {
        throw 'The template of this JDK looks different. Check New-InstallerTemplate.'
    }
    $text = $text.Replace($directory, "$directory`n$component").Replace($reference,
        "$reference`n      <ComponentRef Id=""RemoveProgramsFolder""/>")
    [IO.File]::WriteAllText((Join-Path $Target 'main.wxs'), $text)
}

<#
    JavaFX and SQLite keep their Windows libraries inside .jar files. When LEAKLENS starts, they
    would unpack them to folders where other programs could replace them, and leave them there
    after uninstalling. JavaFX looks in "bin" beside the folder with its .jar files first.
#>
function Copy-NativeLibraries([string] $Jars, [string] $Target) {
    Add-Type -AssemblyName System.IO.Compression.FileSystem
    New-Item -ItemType Directory -Force $Target | Out-Null
    $wanted = @{ 'javafx-graphics-*-win.jar' = '^[^/]+\.dll$'
        'sqlite-jdbc-*.jar' = '^org/sqlite/native/Windows/x86_64/[^/]+\.dll$' }
    foreach ($name in $wanted.Keys) {
        $jar = (Get-Item (Join-Path $Jars $name)).FullName
        $archive = [IO.Compression.ZipFile]::OpenRead($jar)
        try {
            $entries = @($archive.Entries | Where-Object FullName -Match $wanted[$name])
            if ($entries.Count -eq 0) {
                throw "No Windows libraries were found in $jar."
            }
            foreach ($entry in $entries) {
                [IO.Compression.ZipFileExtensions]::ExtractToFile($entry,
                    (Join-Path (Resolve-Path $Target) $entry.Name), $true)
            }
        } finally {
            $archive.Dispose()
        }
    }
}

if ($WixFolder) {
    $env:PATH = "$WixFolder;$env:PATH"
}
if (-not (Get-Command light.exe -ErrorAction SilentlyContinue)) {
    throw 'WiX was not found. Unpack WiX 3.14 and pass its folder with -WixFolder.'
}
$jpackage = Join-Path $env:JAVA_HOME 'bin\jpackage.exe'
if (-not $env:JAVA_HOME -or -not (Test-Path $jpackage)) {
    throw 'jpackage was not found. Set JAVA_HOME to a JDK 21 folder.'
}

Push-Location $project
try {
    [xml] $pom = Get-Content pom.xml
    $version = $pom.project.version
    $number = if ($Development) { $version -replace '-SNAPSHOT$', '' } else { $version }
    if ($number -notmatch '^\d+\.\d+\.\d+$') {
        throw "Windows needs a version such as 2.0.0, but pom.xml says $version."
    }

    # Only these generated folders are replaced. The rest of target stays as it is.
    foreach ($folder in 'target\app', 'target\image', 'target\installer', 'target\template') {
        if (Test-Path $folder) {
            Remove-Item $folder -Recurse -Force
        }
    }

    $goals = @('-B', '-ntp', 'package', 'dependency:copy-dependencies')
    if ($SkipTests) {
        $goals += '-DskipTests'
    }
    Invoke-Checked $Maven $goals
    # These empty files only point to the libraries for each system. Windows needs the others.
    Remove-Item 'target\app\javafx-*.jar' -Exclude '*-win.jar'
    Copy-Item "target\leaklens-$version.jar", LICENSE, packaging\THIRD_PARTY_NOTICES.txt target\app
    Copy-Item packaging\licenses target\app -Recurse

    # Windows shows the description in the task manager and in the installer's properties.
    $about = @('--name', 'LEAKLENS', '--app-version', $number, '--vendor', 'LEAKLENS',
        '--description', 'LEAKLENS', '--copyright', 'Copyright (c) 2026 Paulson Alex Fernandes')

    # A second program for terminals. It uses the same Java and the same options.
    New-Item -ItemType Directory target\template | Out-Null
    $launcher = Join-Path $project 'target\template\cli-launcher.txt'
    [IO.File]::WriteAllLines($launcher, @("main-jar=leaklens-$version.jar",
            'main-class=com.leaklens.cli.LeakLensCli', 'win-console=true',
            'win-menu=false', 'win-shortcut=false', 'description=LEAKLENS command line'))

    # Only the parts of Java that LEAKLENS and its libraries use.
    $modules = 'java.base,java.desktop,java.scripting,java.sql,jdk.jfr,jdk.unsupported'
    Invoke-Checked $jpackage ($about + @('--type', 'app-image', '--input', 'target\app',
            '--main-jar', "leaklens-$version.jar", '--main-class', 'com.leaklens.Main',
            '--add-launcher', "leaklens-cli=$launcher", '--add-modules', $modules, '--icon', 'packaging\leaklens.ico',
            # SQLite otherwise unpacks its library to the temporary folder at every start.
            '--java-options', '-Dorg.sqlite.lib.path=$APPDIR\..\bin',
            # If Java itself crashed, its report could contain text from a scanned file.
            '--java-options', '-XX:+SuppressFatalErrorMessage',
            '--dest', 'target\image'))
    Copy-NativeLibraries 'target\app' 'target\image\LEAKLENS\bin'
    # This folder is for PATH. It gives the program its short name and has nothing else in it.
    Copy-Item packaging\cli\installed 'target\image\LEAKLENS\cli' -Recurse
    Copy-Item packaging\cli\pre-commit 'target\image\LEAKLENS\cli'

    New-InstallerTemplate (Join-Path $project 'target\template')

    # Windows recognises newer versions by this identifier, so it must never change.
    $upgradeId = '7b0e0c0a-5f0b-4d43-9a55-3c6f2f1b8e21'
    # The program must not share a folder with the scan history in %LOCALAPPDATA%\LEAKLENS.
    Invoke-Checked $jpackage ($about + @('--type', 'exe', '--app-image', 'target\image\LEAKLENS',
            '--win-per-user-install', '--install-dir', 'Programs\LEAKLENS',
            '--win-menu', '--win-menu-group', 'LEAKLENS', '--win-shortcut',
            '--win-upgrade-uuid', $upgradeId, '--license-file', 'LICENSE',
            '--resource-dir', 'target\template',
            '--icon', 'packaging\leaklens.ico', '--temp', 'target\installer\work',
            '--dest', 'target\installer'))

    $installer = Get-Item "target\installer\LEAKLENS-$number.exe"
    $hash = (Get-FileHash $installer -Algorithm SHA256).Hash.ToLower()
    [IO.File]::WriteAllText("$($installer.FullName).sha256", "$hash  $($installer.Name)`n")
    Write-Host ''
    Write-Host "Installer: $($installer.FullName)"
    Write-Host ('Size:      {0:N1} MB' -f ($installer.Length / 1MB))
    Write-Host "SHA-256:   $hash"
} finally {
    Pop-Location
}
