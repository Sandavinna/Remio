# Cleanup stuck Android emulator processes and AVD lock files.
# Run in PowerShell:  .\scripts\cleanup-emulator-locks.ps1
# If Android Studio is open, close it first (or run after closing).

$ErrorActionPreference = "SilentlyContinue"

Write-Host "Stopping emulator-related processes..." -ForegroundColor Cyan
@("emulator", "qemu-system-x86_64", "qemu-system-aarch64", "adb") | ForEach-Object {
    Get-Process -Name $_ -ErrorAction SilentlyContinue | Stop-Process -Force -ErrorAction SilentlyContinue
}

$avdRoot = Join-Path $env:USERPROFILE ".android\avd"
if (-not (Test-Path $avdRoot)) {
    Write-Host "No folder found: $avdRoot" -ForegroundColor Yellow
    exit 0
}

Write-Host "Removing lock files under: $avdRoot" -ForegroundColor Cyan
Get-ChildItem -Path $avdRoot -Recurse -Force -ErrorAction SilentlyContinue |
    Where-Object {
        $_.Name -match '\.lock$' -or
        $_.Name -eq 'multiinstance.lock' -or
        $_.Name -eq 'snapshot.lock' -or
        $_.Name -eq 'hardware-qemu.ini.lock'
    } |
    ForEach-Object {
        try {
            Remove-Item -LiteralPath $_.FullName -Recurse -Force -ErrorAction Stop
            Write-Host "  Removed: $($_.FullName)" -ForegroundColor Green
        } catch {
            Write-Host "  Could not remove (close Android Studio): $($_.FullName)" -ForegroundColor Yellow
        }
    }

Write-Host "Done. Close Android Studio if wipe still fails, then run this script again." -ForegroundColor Cyan
