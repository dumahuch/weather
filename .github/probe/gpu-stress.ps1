# PogodaApp: forces the rare video crash (VK_ERROR_DEVICE_LOST). Builds the debug app from branch probe-271, then runs six variants by itself.
# ASCII-only on purpose (Windows PowerShell 5). Result: check-results\gpu-stress-<time>, read by Claude. No phone data is erased.
param([string]$AdbPath = '', [switch]$SkipBuild, [double]$Minutes = 4, [string]$Modes = 'all,rebuild,shots,soft,hidden,plain')
$ErrorActionPreference = 'Continue'
$root = Split-Path -Parent $MyInvocation.MyCommand.Path
Set-Location $root
$branch = 'probe-271'
$pkg = 'io.github.dumahuch.pogodaapp.debug'
$activity = "$pkg/io.github.dumahuch.pogodaapp.MainActivity"
$out = Join-Path (Join-Path $root 'check-results') ('gpu-stress-' + (Get-Date -Format 'yyyyMMdd-HHmm'))
New-Item -ItemType Directory -Path $out -Force | Out-Null
$summary = Join-Path $out 'summary.txt'
function Say($t) { Write-Host $t; Add-Content -Path $summary -Value $t -Encoding UTF8 }
function Fail($t) { Say "ERROR: $t"; Say 'RESULT: FAILED'; exit 1 }

$adb = $AdbPath
if (-not $adb) {
  $sdk = $null
  $lp = Join-Path $root 'local.properties'
  if (Test-Path $lp) {
    $line = Select-String -Path $lp -Pattern '^sdk\.dir=' | Select-Object -First 1
    if ($line) { $sdk = ($line.Line -replace '^sdk\.dir=', '') -replace '\\\\', '\' -replace '\\:', ':' }
  }
  if (-not $sdk -or -not (Test-Path $sdk)) { $sdk = Join-Path $env:LOCALAPPDATA 'Android\Sdk' }
  $adb = Join-Path $sdk 'platform-tools\adb.exe'
}
if (-not (Test-Path $adb)) { Fail "adb not found: $adb" }
& $adb start-server 2>&1 | Out-Null
$all = @(& $adb devices | Select-Object -Skip 1 | Where-Object { $_ -match '\tdevice$' } | ForEach-Object { ($_ -split '\t')[0] })
$phones = @($all | Where-Object { $_ -notmatch '^emulator-' })
if ($phones.Count -eq 0 -and $AdbPath) { $phones = $all }
if ($phones.Count -eq 0) { Fail 'No phone. Connect it by USB, unlock it and allow USB debugging.' }
$phone = $phones[0]
$env:ANDROID_SERIAL = $phone
function Shell([string]$cmd) { return ((& $adb -s $phone shell $cmd 2>$null) -join "`n") }
Say ('Started: ' + (Get-Date -Format 'yyyy-MM-dd HH:mm:ss'))
Say ('Device: ' + (Shell 'getprop ro.product.model').Trim() + ', ' + (Shell 'getprop ro.build.fingerprint').Trim())
$stay = (Shell 'settings get global stay_on_while_plugged_in').Trim()
[void](Shell 'svc power stayon usb')

if (-not $SkipBuild) {
  $gitExe = $null
  $gc = Get-Command git -ErrorAction SilentlyContinue
  if ($gc) { $gitExe = $gc.Source } elseif (Test-Path 'C:\Program Files\Git\cmd\git.exe') { $gitExe = 'C:\Program Files\Git\cmd\git.exe' }
  if (-not $gitExe) { Fail 'git not found' }
  & $gitExe fetch origin "+refs/heads/${branch}:refs/remotes/origin/${branch}" 2>&1 | Out-Null
  if ($LASTEXITCODE -ne 0) { Fail 'git fetch failed (no internet?)' }
  & $gitExe checkout --force -B stand "origin/$branch" 2>&1 | Out-Null
  if ($LASTEXITCODE -ne 0) { Fail 'git checkout failed' }
  Say ('Commit: ' + (& $gitExe rev-parse --short HEAD))
  if (-not $env:JAVA_HOME -or -not (Test-Path (Join-Path $env:JAVA_HOME 'bin\java.exe'))) {
    foreach ($c in @('C:\Program Files\Android\Android Studio\jbr', "$env:LOCALAPPDATA\Programs\Android Studio\jbr", "$env:LOCALAPPDATA\Android\Android Studio\jbr")) {
      if (Test-Path (Join-Path $c 'bin\java.exe')) { $env:JAVA_HOME = $c; break }
    }
  }
  Say 'Building and installing (a few minutes)...'
  $buildLog = Join-Path $out 'build.log'
  & "$root\gradlew.bat" installDebug --console=plain --dependency-verification=lenient *> $buildLog
  if ($LASTEXITCODE -ne 0) { Get-Content $buildLog -Tail 30 | ForEach-Object { Say $_ }; Fail 'Build failed, see build.log' }
  Say 'Build and install: OK'
}

function App-Pid { return (Shell "pidof $pkg").Trim() }
function Start-Mode([string]$m) {
  [void](Shell "am force-stop $pkg")
  Start-Sleep -Seconds 1
  [void](Shell 'input keyevent KEYCODE_WAKEUP')
  [void](Shell "am start -n $activity --es stress $m")
  for ($i = 0; $i -lt 20; $i++) { Start-Sleep -Milliseconds 500; $p = App-Pid; if ($p) { return $p } }
  return ''
}
function Last-Beat { return (Shell 'logcat -d -v brief -s GpuStress:I | tail -n 1').Trim() }
function Last-Exit { return ((Shell "dumpsys activity exit-info $pkg | grep -m1 'reason='") -replace '^\s+', '') }

try {
  $script:locked = $false
  if ((Shell 'dumpsys window | grep -m1 mDreamingLockscreen') -match 'mDreamingLockscreen=true') { Say 'WARNING: the phone looks locked. Unlock it now.'; Start-Sleep -Seconds 15 }
  [void](Shell 'logcat -G 16M')
  $table = @()
  foreach ($m in ($Modes -split ',')) {
    [void](Shell 'logcat -c')
    $crashes = 0; $times = @(); $steps = 0; $shots = 0; $builds = 0; $other = 0
    $sw = [System.Diagnostics.Stopwatch]::StartNew()
    $id = Start-Mode $m
    $born = $sw.Elapsed.TotalSeconds
    if (-not $id) { Say "WARNING: $m did not start" }
    $shotDone = $false
    $checked = $false
    while ($sw.Elapsed.TotalMinutes -lt $Minutes) {
      Start-Sleep -Seconds 2
      if (-not $shotDone -and ($sw.Elapsed.TotalSeconds - $born) -gt 25) {
        [void](Shell 'screencap -p /sdcard/pogoda_check.png')
        & $adb -s $phone pull /sdcard/pogoda_check.png (Join-Path $out "$m.png") 2>&1 | Out-Null
        $shotDone = $true
      }
      if (-not $checked -and $crashes -eq 0 -and $m -ne 'plain' -and ($sw.Elapsed.TotalSeconds - $born) -gt 45) {
        $checked = $true
        $beat = Last-Beat
        if ($beat -notmatch 'shots=[1-9]') { Fail "variant $m draws no sky ($beat). Open PogodaApp debug, check that the weather is shown, then run again." }
      }
      $now = App-Pid
      if ($now -eq $id -and $now) {
        if ((Shell 'dumpsys window | grep mCurrentFocus') -notmatch [regex]::Escape($pkg)) {
          # A system window (a crash message, the shade) may cover the app: bring it back without a restart.
          [void](Shell 'cmd statusbar collapse'); [void](Shell "am start -n $activity"); $other++
        }
        continue
      }
      $lived = [int]($sw.Elapsed.TotalSeconds - $born)
      Start-Sleep -Seconds 3
      $beat = Last-Beat
      if ($beat -match 'shots=(\d+) builds=(\d+)') { $shots += [int]$Matches[1]; $builds += [int]$Matches[2] }
      $why = Last-Exit
      if ($why -match 'NATIVE') { $crashes++; $times += $lived }
      Say "  $m : the app ended after $lived s ; $beat ; $why"
      $n = @(Get-ChildItem $out -Filter "$m-end-*.txt").Count + 1
      & $adb -s $phone logcat -d -v threadtime -t 3000 > (Join-Path $out "$m-end-$n.txt") 2>&1
      $id = Start-Mode $m
      $born = $sw.Elapsed.TotalSeconds
    }
    $beat = Last-Beat
    if ($beat -match 'shots=(\d+) builds=(\d+)') { $shots += [int]$Matches[1]; $builds += [int]$Matches[2] }
    if (-not $beat) { Say "WARNING: $m gave no heartbeat, the variant did not run" }
    elseif ($shots -eq 0 -and $m -ne 'plain') { Say "WARNING: $m made no sky snapshots (no forecast on the phone?), the variant proves nothing" }
    & $adb -s $phone logcat -d -v threadtime > (Join-Path $out "$m-log.txt") 2>&1
    Say ("MODE $m : video crashes $crashes, seconds before each: [" + ($times -join ', ') + "], snapshots $shots, glass builds $builds, returned to front $other")
  }
  Shell "dumpsys activity exit-info $pkg" | Set-Content -Path (Join-Path $out 'exit-info.txt') -Encoding UTF8
  Shell 'dumpsys dropbox --print data_app_native_crash' | Set-Content -Path (Join-Path $out 'native-crashes.txt') -Encoding UTF8
  Say 'RESULT: OK'
} finally {
  [void](Shell "am force-stop $pkg")
  if ($stay -match '^\d+$') { [void](Shell "settings put global stay_on_while_plugged_in $stay") }
}
