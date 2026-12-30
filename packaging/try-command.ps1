<#
.SYNOPSIS
    Tries an installed LEAKLENS command line: exit codes, reports and the hook for Git.

.DESCRIPTION
    Works in a new temporary folder and removes it afterwards. The command also has to be in PATH
    as "leaklens", because the hook looks for it there.

.EXAMPLE
    .\packaging\try-command.ps1 -Command "$env:LOCALAPPDATA\Programs\LEAKLENS\cli\leaklens.cmd"
#>
param(
    # Full path of the command.
    [Parameter(Mandatory)] [string] $Command,
    # Full path of bash.exe from Git for Windows. Without it, Git's shell is not tried.
    [string] $GitBash = ''
)

$ErrorActionPreference = 'Stop'
$hook = Join-Path $PSScriptRoot 'cli\pre-commit'

function Expect([int] $Code, [string[]] $Arguments) {
    $ErrorActionPreference = 'Continue' # Messages are not failures. The exit code decides.
    $script:text = (& $Command @Arguments 2>&1 | Out-String)
    Write-Host "leaklens $Arguments`n$script:text"
    if ($LASTEXITCODE -ne $Code) {
        throw "Expected $Code, but got ${LASTEXITCODE}: $Arguments"
    }
}

$folder = Join-Path ([IO.Path]::GetTempPath()) "leaklens try $([Guid]::NewGuid())"
New-Item -ItemType Directory $folder | Out-Null
Push-Location $folder
try {
    Expect 0 @('version')
    Expect 4 @('scan')
    Set-Content a.yml 'a: b'
    Expect 0 @('scan')
    Set-Content b.yml 'password: sunflower'
    Expect 1 @('scan', $folder)
    if ($text -match 'sunflower') { throw 'The credential was shown.' }
    Expect 1 @('scan', '--format', 'json', '--output', 'report.json')
    if ((Get-Content report.json -Raw | ConvertFrom-Json).findings[0].path -ne 'b.yml') {
        throw 'The report is wrong.'
    }
    Expect 0 @('scan', '--exclude', '*b.yml')
    Expect 2 @('scan', '--unknown')
    Expect 1 @('scan', '--incremental')
    Expect 1 @('scan', '--incremental')
    if ($text -notmatch '[1-9] files? did not have to be searched again') {
        throw 'Nothing was remembered.'
    }
    if ($GitBash) {
        & $GitBash -c 'leaklens scan --exclude="*b.yml"'
        if ($LASTEXITCODE -ne 0) { throw "Git's shell: $LASTEXITCODE" }
    }

    git init -q -b main .
    git config user.name T
    git config user.email t@example.invalid
    Copy-Item $hook .git\hooks\pre-commit
    git add b.yml
    $ErrorActionPreference = 'Continue' # Git also writes ordinary messages as errors.
    $commit = git commit -m x 2>&1 | Out-String
    if ($LASTEXITCODE -ne 1 -or $commit -notmatch '1 new potential credential found') {
        throw "The commit was not stopped correctly: $commit"
    }
    git reset -q
    git add a.yml
    git commit -q -m x
    if ($LASTEXITCODE -ne 0) { throw 'A commit without a credential was stopped.' }
    Write-Host 'Everything works.'
} finally {
    Pop-Location
    Remove-Item $folder -Recurse -Force
}
exit 0
