# SPDX-License-Identifier: Apache-2.0
param(
    [Parameter(Mandatory = $true)][string]$Jar,
    [string]$JavaExecutable = 'C:\Program Files\Java\jdk-21.0.12.1\bin\java.exe',
    [Parameter(Mandatory = $true)][string]$Root,
    [Parameter(Mandatory = $true)][string]$Output,
    [string]$Start = '.',
    [string]$Changed,
    [string]$StopFile = 'D:\mop-lab\M3-MOP-STOP'
)

$ErrorActionPreference = 'Stop'
$resolvedRoot = [System.IO.Path]::GetFullPath($Root)
$resolvedOutput = [System.IO.Path]::GetFullPath($Output)
$resolvedJar = [System.IO.Path]::GetFullPath($Jar)
$resolvedJava = [System.IO.Path]::GetFullPath($JavaExecutable)
$resolvedStop = [System.IO.Path]::GetFullPath($StopFile)
foreach ($path in @($resolvedRoot, $resolvedOutput, $resolvedJar, $resolvedStop)) {
    if (-not $path.StartsWith('D:\', [System.StringComparison]::OrdinalIgnoreCase)) {
        throw "Work, input copies and receipts must stay on D:: $path"
    }
}
if (-not (Test-Path -LiteralPath $resolvedJava -PathType Leaf)) {
    throw "JDK executable is missing: $resolvedJava"
}
if (Test-Path -LiteralPath $resolvedStop) {
    throw "Stop file exists: $resolvedStop"
}

$sourceRoot = [System.IO.Path]::GetFullPath((Join-Path $resolvedRoot $Start))
$sourceFiles = Get-ChildItem -LiteralPath $sourceRoot -Filter '*.java' -File -Recurse
$sourceBytes = ($sourceFiles | Measure-Object -Property Length -Sum).Sum
$argumentList = @('-jar', $resolvedJar, 'deps', $resolvedRoot, $resolvedOutput, "--start=$Start")
if ($Changed) { $argumentList += "--changed=$Changed" }
$quoted = $argumentList | ForEach-Object { '"' + $_.Replace('"', '\"') + '"' }

$startUtc = [DateTime]::UtcNow.ToString('o')
$watch = [System.Diagnostics.Stopwatch]::StartNew()
$startInfo = New-Object System.Diagnostics.ProcessStartInfo
$startInfo.FileName = $resolvedJava
$startInfo.Arguments = $quoted -join ' '
$startInfo.WorkingDirectory = Split-Path -Parent $resolvedJar
$startInfo.UseShellExecute = $false
$startInfo.CreateNoWindow = $true
$startInfo.RedirectStandardOutput = $true
$startInfo.RedirectStandardError = $true
$javaProcess = New-Object System.Diagnostics.Process
$javaProcess.StartInfo = $startInfo
if (-not $javaProcess.Start()) { throw 'Could not start the dependency catalogue JVM.' }
$peakWorkingSet = $javaProcess.WorkingSet64
try {
    $javaProcess.PriorityClass = [System.Diagnostics.ProcessPriorityClass]::BelowNormal
} catch {
    $javaProcess.Kill()
    throw "Could not set BelowNormal priority; terminated the catalogue process. $($_.Exception.Message)"
}
$stdoutTask = $javaProcess.StandardOutput.ReadToEndAsync()
$stderrTask = $javaProcess.StandardError.ReadToEndAsync()
$stopTriggered = $false
while (-not $javaProcess.HasExited) {
    $javaProcess.Refresh()
    if ($javaProcess.WorkingSet64 -gt $peakWorkingSet) { $peakWorkingSet = $javaProcess.WorkingSet64 }
    if (Test-Path -LiteralPath $resolvedStop) {
        $stopTriggered = $true
        $javaProcess.Kill()
        break
    }
    Start-Sleep -Milliseconds 200
}
$javaProcess.WaitForExit()
$watch.Stop()
$stdout = $stdoutTask.GetAwaiter().GetResult()
$stderr = $stderrTask.GetAwaiter().GetResult()
$exitCode = $javaProcess.ExitCode
$metrics = [ordered]@{
    start_utc = $startUtc
    mode = 'java-dependency-catalogue'
    process_id = $javaProcess.Id
    command = "$resolvedJava $($argumentList -join ' ')"
    priority = 'BelowNormal'
    source_files = $sourceFiles.Count
    source_bytes = $sourceBytes
    stop_file = $resolvedStop
    stop_triggered = $stopTriggered
    wall_seconds = [Math]::Round($watch.Elapsed.TotalSeconds, 6)
    cpu_seconds = [Math]::Round($javaProcess.TotalProcessorTime.TotalSeconds, 6)
    sampled_peak_working_set_bytes = $peakWorkingSet
    working_set_sample_interval_ms = 200
    exit_code = $exitCode
}
New-Item -ItemType Directory -Path $resolvedOutput -Force | Out-Null
[System.IO.File]::WriteAllText((Join-Path $resolvedOutput 'PROCESS_METRICS.json'),
    ($metrics | ConvertTo-Json -Depth 5), [System.Text.UTF8Encoding]::new($false))
[System.IO.File]::WriteAllText((Join-Path $resolvedOutput 'run.stdout.txt'), $stdout,
    [System.Text.UTF8Encoding]::new($false))
[System.IO.File]::WriteAllText((Join-Path $resolvedOutput 'run.stderr.txt'), $stderr,
    [System.Text.UTF8Encoding]::new($false))
Write-Output ($metrics | ConvertTo-Json -Depth 5)
Write-Output $stdout
if ($stderr) { Write-Output $stderr }
if ($exitCode -ne 0) { exit $exitCode }
