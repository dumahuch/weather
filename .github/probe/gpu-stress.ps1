# PogodaApp: checks the fix of the video driver failure (VK_ERROR_DEVICE_LOST). Builds the old app (branch probe-271-old), takes
# pictures and frame times, then builds the fixed app (branch probe-271), does the same and lets it use itself for hours.
# ASCII-only on purpose (Windows PowerShell 5). Result: check-results\gpu-stress-<time>, read by Claude. No phone data is erased.
param([string]$AdbPath = '', [switch]$SkipBuild, [double]$Hours = 2.5, [double]$Slice = 10, [double]$OldMinutes = 5, [int]$Need = 3, [int]$LookSeconds = 90)
$ErrorActionPreference = 'Continue'
$root = Split-Path -Parent $MyInvocation.MyCommand.Path
Set-Location $root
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
# The computer must not fall asleep while this window is open (ends with the window).
if ($env:OS -eq 'Windows_NT') {
  Add-Type -Namespace Pogoda -Name Power -MemberDefinition '[DllImport("kernel32.dll")] public static extern uint SetThreadExecutionState(uint flags);'
  [void][Pogoda.Power]::SetThreadExecutionState([uint32]2147483649)
}
function Shell([string]$cmd) { return ((& $adb -s $phone shell $cmd 2>$null) -join "`n") }
Say ('Started: ' + (Get-Date -Format 'yyyy-MM-dd HH:mm:ss'))
Say ('Device: ' + (Shell 'getprop ro.product.model').Trim() + ', ' + (Shell 'getprop ro.build.fingerprint').Trim())
$stay = (Shell 'settings get global stay_on_while_plugged_in').Trim()
[void](Shell 'svc power stayon usb')

function Build-App([string]$branch, [string]$name) {
  if ($SkipBuild) { return }
  $gitExe = $null
  $gc = Get-Command git -ErrorAction SilentlyContinue
  if ($gc) { $gitExe = $gc.Source } elseif (Test-Path 'C:\Program Files\Git\cmd\git.exe') { $gitExe = 'C:\Program Files\Git\cmd\git.exe' }
  if (-not $gitExe) { Fail 'git not found' }
  & $gitExe fetch origin "+refs/heads/${branch}:refs/remotes/origin/${branch}" 2>&1 | Out-Null
  if ($LASTEXITCODE -ne 0) { Fail 'git fetch failed (no internet?)' }
  & $gitExe checkout --force -B stand "origin/$branch" 2>&1 | Out-Null
  if ($LASTEXITCODE -ne 0) { Fail 'git checkout failed' }
  Say ("Commit ($name): " + (& $gitExe rev-parse --short HEAD))
  if (-not $env:JAVA_HOME -or -not (Test-Path (Join-Path $env:JAVA_HOME 'bin\java.exe'))) {
    foreach ($c in @('C:\Program Files\Android\Android Studio\jbr', "$env:LOCALAPPDATA\Programs\Android Studio\jbr", "$env:LOCALAPPDATA\Android\Android Studio\jbr")) {
      if (Test-Path (Join-Path $c 'bin\java.exe')) { $env:JAVA_HOME = $c; break }
    }
  }
  Say "Building and installing the $name app (a few minutes)..."
  $buildLog = Join-Path $out "build-$name.log"
  & "$root\gradlew.bat" installDebug --console=plain --dependency-verification=lenient *> $buildLog
  if ($LASTEXITCODE -ne 0) { Get-Content $buildLog -Tail 30 | ForEach-Object { Say $_ }; Fail "Build failed, see build-$name.log" }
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
  # Runs one variant for $limit minutes or until $stop crashes. Returns the crashes and the minutes of use.
  function Run-Mode([string]$m, [double]$limit, [int]$stop, [string]$name) {
    [void](Shell 'logcat -c')
    $crashes = 0; $times = @(); $pages = 0; $shots = 0; $builds = 0; $drags = 0; $other = 0
    $sw = [System.Diagnostics.Stopwatch]::StartNew()
    $id = Start-Mode $m
    $born = $sw.Elapsed.TotalSeconds
    if (-not $id) { Say "WARNING: $m did not start" }
    $shotDone = (Test-Path (Join-Path $out "$name-1.png")); $checked = $false; $told = 0
    while ($sw.Elapsed.TotalMinutes -lt $limit -and $crashes -lt $stop) {
      Start-Sleep -Seconds 2
      $age = $sw.Elapsed.TotalSeconds - $born
      if (-not $shotDone -and $age -gt 25) {
        foreach ($k in 1, 2, 3) {
          [void](Shell 'screencap -p /sdcard/pogoda_check.png')
          & $adb -s $phone pull /sdcard/pogoda_check.png (Join-Path $out "$name-$k.png") 2>&1 | Out-Null
        }
        $shotDone = $true
      }
      if (-not $checked -and $age -gt 60) {
        $checked = $true
        $beat = Last-Beat
        if ($crashes -eq 0 -and $beat -and $beat -notmatch 'shots=[1-9].*pages=[1-9]') { Fail "variant $m does not work ($beat). Open PogodaApp debug, check that the weather is shown, then run again." }
      }
      if ([int][math]::Floor($sw.Elapsed.TotalMinutes / 5) -gt $told) { $told = [int][math]::Floor($sw.Elapsed.TotalMinutes / 5); Write-Host "  $name : $([int]$sw.Elapsed.TotalMinutes) min of up to $([int]$limit), crashes $crashes" }
      $now = App-Pid
      if ($now -eq $id -and $now) {
        if ((Shell 'dumpsys window | grep mCurrentFocus') -notmatch [regex]::Escape($pkg)) {
          [void](Shell 'cmd statusbar collapse'); [void](Shell 'input keyevent KEYCODE_WAKEUP'); [void](Shell "am start -n $activity"); $other++
        }
        continue
      }
      # The phone may have been unplugged: that is not a crash.
      if (-not (Shell 'getprop ro.product.model').Trim()) { Fail 'The phone is not connected any more. The stages above are saved.' }
      $lived = [int]($sw.Elapsed.TotalSeconds - $born)
      Start-Sleep -Seconds 3
      $beat = Last-Beat
      if ($beat -match 'shots=(\d+) builds=(\d+) pages=(\d+) drags=(\d+)') { $shots += [int]$Matches[1]; $builds += [int]$Matches[2]; $pages += [int]$Matches[3]; $drags += [int]$Matches[4] }
      $why = Last-Exit
      if ($why -match 'NATIVE|status=6') { $crashes++; $times += $lived }
      Say "  $name : the app ended after $lived s ; $beat ; $why"
      $n = @(Get-ChildItem $out -Filter "$name-end-*.txt").Count + 1
      & $adb -s $phone logcat -d -v threadtime -t 4000 > (Join-Path $out "$name-end-$n.txt") 2>&1
      [void](Shell 'logcat -c')
      $id = Start-Mode $m
      $born = $sw.Elapsed.TotalSeconds
    }
    $beat = Last-Beat
    if ($beat -match 'shots=(\d+) builds=(\d+) pages=(\d+) drags=(\d+)') { $shots += [int]$Matches[1]; $builds += [int]$Matches[2]; $pages += [int]$Matches[3]; $drags += [int]$Matches[4] }
    elseif ($crashes -eq 0) { Say "WARNING: $m gave no heartbeat, the variant did not run" }
    $min = [math]::Round($sw.Elapsed.TotalMinutes, 1)
    $gfx = Shell "dumpsys gfxinfo $pkg"
    $gfx | Add-Content -Path (Join-Path $out "$name-gfxinfo.txt") -Encoding UTF8
    $frames = @($gfx -split "`n" | Where-Object { $_ -match '^(Total frames|Janky frames:|50th|90th|95th|99th|50th gpu|90th gpu|95th gpu|99th gpu)' } | Select-Object -First 9 | ForEach-Object { $_.Trim() }) -join '; '
    $mem = Shell "dumpsys meminfo $pkg"
    $mem | Add-Content -Path (Join-Path $out "$name-meminfo.txt") -Encoding UTF8
    $graphics = @($mem -split "`n" | Where-Object { $_ -match '^\s*(Graphics:|TOTAL PSS:)' } | ForEach-Object { $_.Trim() -replace '\s+', ' ' }) -join '; '
    Say "FRAMES $name : $frames ; $graphics"
    Say ("APP $name : video crashes $crashes in $min min, seconds before each: [" + ($times -join ', ') + "], pages $pages, drags $drags, snapshots $shots, glass builds $builds, returned to front $other")
    return [pscustomobject]@{ Crashes = $crashes; Minutes = $min }
  }

  # Pictures of the standing page in four weathers, to compare the glass before and after.
  function Take-Looks([string]$name) {
    [void](Shell 'logcat -c')
    [void](Start-Mode 'look')
    $seen = @{}
    $sw = [System.Diagnostics.Stopwatch]::StartNew()
    while ($sw.Elapsed.TotalSeconds -lt $LookSeconds) {
      Start-Sleep -Seconds 1
      $beat = Last-Beat
      if ($beat -match 'look=end') { break }
      if ($beat -match 'look=(\d)' -and -not $seen[$Matches[1]]) {
        $k = $Matches[1]; $seen[$k] = $true
        [void](Shell 'screencap -p /sdcard/pogoda_check.png')
        & $adb -s $phone pull /sdcard/pogoda_check.png (Join-Path $out "look-$k-$name.png") 2>&1 | Out-Null
      }
    }
    Say "LOOK $name : pictures $($seen.Count) of 4"
  }

  Build-App 'probe-271-old' 'old'
  Take-Looks 'old'
  [void](Run-Mode 'real' $OldMinutes 999 'old')
  Build-App 'probe-271' 'fixed'
  Take-Looks 'fixed'
  Say "Long run of the fixed app: up to $Hours h"
  $total = [System.Diagnostics.Stopwatch]::StartNew()
  $crashes = 0; $minutes = 0.0
  while ($total.Elapsed.TotalHours -lt $Hours) {
    $res = Run-Mode 'real' $Slice 999 'fixed'
    $crashes += $res.Crashes; $minutes += $res.Minutes
    Say "FIXED SO FAR : video crashes $crashes in $([math]::Round($minutes)) min"
    if ($crashes -ge $Need) { Say 'The fix does not help, finished early'; break }
  }
  Shell "dumpsys activity exit-info $pkg" | Set-Content -Path (Join-Path $out 'exit-info.txt') -Encoding UTF8
  Shell 'dumpsys dropbox --print data_app_native_crash' | Set-Content -Path (Join-Path $out 'native-crashes.txt') -Encoding UTF8
  Say 'RESULT: OK'
} finally {
  [void](Shell "am force-stop $pkg")
  if ($stay -match '^\d+$') { [void](Shell "settings put global stay_on_while_plugged_in $stay") }
}
