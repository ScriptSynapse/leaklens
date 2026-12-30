<#
.SYNOPSIS
    Starts an installed LEAKLENS, waits for its window and closes it again.

.EXAMPLE
    .\packaging\try-window.ps1 -Program "$env:LOCALAPPDATA\Programs\LEAKLENS\LEAKLENS.exe"
#>
param([Parameter(Mandatory)] [string] $Program)

$ErrorActionPreference = 'Stop'

# The program can start a second process of the same name, and that one has the window.
function Find-Program {
    Get-Process LEAKLENS -ErrorAction SilentlyContinue | Where-Object Path -EQ $Program
}

if (Find-Program) {
    throw 'LEAKLENS is already open.'
}
Start-Process $Program
$window = $null
for ($i = 0; $i -lt 60 -and !$window; $i++) {
    Start-Sleep 1
    $window = Find-Program | Where-Object MainWindowHandle -NE 0 | Select-Object -First 1
}
if (!$window) {
    throw 'No window appeared.'
}
Start-Sleep 5 # The services start after the window.
$window.Refresh()
Write-Host "Window: $($window.MainWindowTitle), version $($window.MainModule.FileVersionInfo.ProductVersion)"
$window.CloseMainWindow() | Out-Null
for ($i = 0; $i -lt 30 -and (Find-Program); $i++) {
    Start-Sleep 1
}
if (Find-Program) {
    throw 'LEAKLENS did not close.'
}
