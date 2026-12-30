<#
.SYNOPSIS
    Builds the LEAKLENS package for the Microsoft Store.

.DESCRIPTION
    Packs the program folder that build-installer.ps1 has created, so run that first.

    The three identity values are shown in Partner Center, under Product management > Product
    identity, after the name LEAKLENS has been reserved. Never invent them: the Store refuses
    a package with any other identity.

    The package is not signed. Microsoft signs it after certification. Windows therefore does not
    install it directly, see docs/MICROSOFT_STORE_PACKAGING.md.

    The result is target\msix\LEAKLENS-<version>.msix.

.EXAMPLE
    .\packaging\build-msix.ps1 -Name <Name> -Publisher <Publisher> `
        -PublisherDisplayName <PublisherDisplayName> -MakeAppx C:\tools\sdk\makeappx.exe
#>
param(
    # Package/Identity/Name
    [Parameter(Mandatory)] [string] $Name,
    # Package/Identity/Publisher, which starts with CN=
    [Parameter(Mandatory)] [ValidatePattern('^CN=.+')] [string] $Publisher,
    # Package/Properties/PublisherDisplayName
    [Parameter(Mandatory)] [string] $PublisherDisplayName,
    # Full path of makeappx.exe from the Windows SDK. Not needed if it is on PATH.
    [string] $MakeAppx = 'makeappx.exe',
    # Only prepares the folder target\msix\package, without packing it.
    [switch] $LayoutOnly,
    # Also accepts a version that ends in -SNAPSHOT, to try the package. The Store must not get it.
    [switch] $Development
)

$ErrorActionPreference = 'Stop'
Push-Location (Split-Path $PSScriptRoot -Parent)
try {
    [xml] $pom = Get-Content pom.xml
    $version = $pom.project.version
    $number = if ($Development) { $version -replace '-SNAPSHOT$', '' } else { $version }
    if ($number -notmatch '^\d+\.\d+\.\d+$') {
        throw "The Store needs a version such as 2.1.1, but pom.xml says $version."
    }
    $program = 'target\image\LEAKLENS'
    if (-not (Test-Path "$program\app\leaklens-$version.jar")) {
        throw "Version $version was not found in $program. Run build-installer.ps1 first."
    }

    # Only this generated folder is replaced.
    if (Test-Path target\msix) {
        Remove-Item target\msix -Recurse -Force
    }
    $package = 'target\msix\package'
    New-Item -ItemType Directory -Force "$package\Assets" | Out-Null
    Copy-Item "$program\*" $package -Recurse
    # Windows supplies the short name "leaklens" itself, see the manifest.
    Remove-Item "$package\cli\leaklens", "$package\cli\leaklens.cmd"

    & (Join-Path $env:JAVA_HOME 'bin\java.exe') packaging\IconMaker.java "$package\Assets"
    if ($LASTEXITCODE -ne 0) {
        throw 'The images could not be drawn.'
    }

    # The Store reserves the fourth number for itself.
    $values = @{ '@NAME@' = $Name; '@PUBLISHER@' = $Publisher; '@VERSION@' = "$number.0"
        '@PUBLISHER_DISPLAY_NAME@' = $PublisherDisplayName }
    $manifest = [IO.File]::ReadAllText((Resolve-Path packaging\msix\AppxManifest.xml))
    foreach ($key in $values.Keys) {
        $manifest = $manifest.Replace($key, [Security.SecurityElement]::Escape($values[$key]))
    }
    [xml] $manifest | Out-Null # Stops here if the result is not valid XML.
    [IO.File]::WriteAllText((Join-Path (Resolve-Path $package) 'AppxManifest.xml'), $manifest)

    if ($LayoutOnly) {
        Write-Host "Package folder: $(Resolve-Path $package)"
        return
    }
    $target = "target\msix\LEAKLENS-$number.msix"
    # makeappx also checks the manifest against the rules of Windows.
    & $MakeAppx pack /d $package /p $target /o /h SHA256
    if ($LASTEXITCODE -ne 0) {
        throw "makeappx failed with exit code $LASTEXITCODE."
    }
    Write-Host "Package: $(Resolve-Path $target)"
    Write-Host "SHA-256: $((Get-FileHash $target -Algorithm SHA256).Hash.ToLower())"
} finally {
    Pop-Location
}
