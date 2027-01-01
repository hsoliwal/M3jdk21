# SPDX-License-Identifier: Apache-2.0
param(
    [Parameter(Mandatory = $true)][string]$Jar,
    [string]$JavaExecutable = 'C:\Program Files\Java\jdk-21.0.12.1\bin\java.exe',
    [Parameter(Mandatory = $true)][string]$Root,
    [Parameter(Mandatory = $true)][string]$Output,
    [string]$CacheDir,
    [string]$StopFile = 'D:\mop-lab\M3-MOP-STOP',
    [ValidateRange(1, 256)][int]$Parallel = 80,
    [ValidateRange(1, 4096)][int]$Shards = 80,
    [switch]$UseCache
)

$ErrorActionPreference = 'Stop'
$resolvedRoot = [System.IO.Path]::GetFullPath($Root)
$resolvedOutput = [System.IO.Path]::GetFullPath($Output)
$resolvedJar = [System.IO.Path]::GetFullPath($Jar)
$resolvedJava = [System.IO.Path]::GetFullPath($JavaExecutable)
$resolvedCache = if ($CacheDir) { [System.IO.Path]::GetFullPath($CacheDir) } else { $null }
$resolvedStop = if ($StopFile) { [System.IO.Path]::GetFullPath($StopFile) } else { $null }
foreach ($path in @($resolvedRoot, $resolvedOutput, $resolvedJar) + @($resolvedCache, $resolvedStop)) {
    if ($path -and -not $path.StartsWith('D:\', [System.StringComparison]::OrdinalIgnoreCase)) {
        throw "Work, input copies, cache, and receipts must stay on D:: $path"
    }
}
if (-not (Test-Path -LiteralPath $resolvedJava -PathType Leaf)) {
    throw "JDK executable is missing: $resolvedJava"
}
if ($UseCache -and -not $resolvedCache) {
    throw 'UseCache requires CacheDir.'
}
if (-not $UseCache -and $resolvedCache) {
    throw 'CacheDir is only accepted with UseCache.'
}
if ($resolvedStop -and (Test-Path -LiteralPath $resolvedStop)) {
    throw "Stop file exists: $resolvedStop"
}

$java = $resolvedJava
$argumentList = @('-jar', $resolvedJar, 'atoms', $resolvedRoot, $resolvedOutput,
    '--start=.', "--shards=$Shards", "--parallel=$Parallel")
if ($UseCache) {
    $argumentList += "--cache-dir=$resolvedCache"
    if ($resolvedStop) { $argumentList += "--stop-file=$resolvedStop" }
}
$quoted = $argumentList | ForEach-Object { '"' + $_.Replace('"', '\"') + '"' }

$startUtc = [DateTime]::UtcNow.ToString('o')
$watch = [System.Diagnostics.Stopwatch]::StartNew()
$startInfo = New-Object System.Diagnostics.ProcessStartInfo
$startInfo.FileName = $java
$startInfo.Arguments = $quoted -join ' '
$startInfo.WorkingDirectory = Split-Path -Parent $resolvedJar
$startInfo.UseShellExecute = $false
$startInfo.CreateNoWindow = $true
$startInfo.RedirectStandardOutput = $true
$startInfo.RedirectStandardError = $true
$javaProcess = New-Object System.Diagnostics.Process
$javaProcess.StartInfo = $startInfo
if (-not $javaProcess.Start()) { throw 'Could not start the MOP census JVM.' }
$peakWorkingSet = $javaProcess.WorkingSet64
try {
    $javaProcess.PriorityClass = [System.Diagnostics.ProcessPriorityClass]::BelowNormal
} catch {
    $javaProcess.Kill()
    throw "Could not set BelowNormal priority; terminated the census process. $($_.Exception.Message)"
}
$stdoutTask = $javaProcess.StandardOutput.ReadToEndAsync()
$stderrTask = $javaProcess.StandardError.ReadToEndAsync()
$stopTriggered = $false
while (-not $javaProcess.HasExited) {
    $javaProcess.Refresh()
    if ($javaProcess.WorkingSet64 -gt $peakWorkingSet) { $peakWorkingSet = $javaProcess.WorkingSet64 }
    if ($resolvedStop -and (Test-Path -LiteralPath $resolvedStop) -and -not $UseCache) {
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
$cpuSeconds = $javaProcess.TotalProcessorTime.TotalSeconds
$processId = $javaProcess.Id

New-Item -ItemType Directory -Path $resolvedOutput -Force | Out-Null
[System.IO.File]::WriteAllText((Join-Path $resolvedOutput 'run.stdout.txt'), $stdout,
    [System.Text.UTF8Encoding]::new($false))
[System.IO.File]::WriteAllText((Join-Path $resolvedOutput 'run.stderr.txt'), $stderr,
    [System.Text.UTF8Encoding]::new($false))
$metrics = [ordered]@{
    start_utc = $startUtc
    mode = if ($UseCache) { 'incremental-cache' } else { 'clean-comparator' }
    process_id = $processId
    command = "$java $($argumentList -join ' ')"
    priority = 'BelowNormal'
    parallel = $Parallel
    shards = $Shards
    stop_file = $resolvedStop
    stop_triggered = $stopTriggered
    wall_seconds = [Math]::Round($watch.Elapsed.TotalSeconds, 6)
    cpu_seconds = [Math]::Round($cpuSeconds, 6)
    sampled_peak_working_set_bytes = $peakWorkingSet
    working_set_sample_interval_ms = 200
    exit_code = $exitCode
}
$json = $metrics | ConvertTo-Json -Depth 5
[System.IO.File]::WriteAllText((Join-Path $resolvedOutput 'PROCESS_METRICS.json'), $json,
    [System.Text.UTF8Encoding]::new($false))
Write-Output $json
Write-Output $stdout
if ($stderr) { Write-Output $stderr }
if ($exitCode -ne 0) { exit $exitCode }
