# Runs the Phase 2A recovery tasks one by one on Windows and records each real result.
# Usage (PowerShell, project root):  powershell -ExecutionPolicy Bypass -File tools\recover-build.ps1
# Nothing is skipped or relaxed: dependency verification is never disabled here.
$ErrorActionPreference = 'Continue'
$tasks = @('clean','testDebugUnitTest','lintDebug','assembleDebug','assembleRelease','assembleDebugAndroidTest')
New-Item -ItemType Directory -Force -Path build-recovery | Out-Null
$report = @('| Task | Exit code | Seconds | Log |','|---|---|---|---|')
foreach ($t in $tasks) {
    $log = "build-recovery\$t.log"
    $sw = [Diagnostics.Stopwatch]::StartNew()
    & .\gradlew.bat --no-configuration-cache $t *> $log
    $code = $LASTEXITCODE
    $sw.Stop()
    $report += "| $t | $code | $([int]$sw.Elapsed.TotalSeconds) | $log |"
    Write-Host "$t -> exit $code"
}
$report | Set-Content build-recovery\RESULTS.md
Get-Content build-recovery\RESULTS.md
Write-Host "APKs:"; Get-ChildItem -Recurse -Filter *.apk app\build\outputs | ForEach-Object { $_.FullName }
