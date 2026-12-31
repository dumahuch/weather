# PogodaApp: снимки «Карты» с телефона для README и магазинов (шаг 279в).
# Меняет на телефоне только язык самого приложения и вид строки состояния (демонстрационный режим Android);
# в конце возвращает как было. Размер и плотность экрана не трогает, ничего не ставит и не удаляет из приложений.
param([string]$AdbPath = '')
$ErrorActionPreference = 'Continue'
try { [Console]::OutputEncoding = [System.Text.Encoding]::UTF8 } catch {}
$root = Split-Path -Parent $MyInvocation.MyCommand.Path
$out = Join-Path (Join-Path $root 'check-results') 'map'
New-Item -ItemType Directory -Path $out -Force | Out-Null
function Stop-Here($t) { Write-Host "ОШИБКА: $t"; exit 1 }

$adb = $AdbPath
if (-not $adb) {
  $sdk = $null
  $lp = Join-Path $root 'local.properties'
  if (Test-Path $lp) {
    $line = Select-String -Path $lp -Pattern '^sdk\.dir=' | Select-Object -First 1
    if ($line) { $sdk = ($line.Line -replace '^sdk\.dir=', '') -replace '\\\\', '\' -replace '\\:', ':' }
  }
  if (-not $sdk -or -not (Test-Path $sdk)) { $sdk = Join-Path $env:LOCALAPPDATA 'Android\Sdk' }
  $adb = Join-Path (Join-Path $sdk 'platform-tools') 'adb.exe'
}
if (-not (Test-Path $adb)) { Stop-Here "не найден adb: $adb" }

& $adb start-server 2>&1 | Out-Null
$phones = @(& $adb devices | Select-Object -Skip 1 | Where-Object { $_ -match '\tdevice$' } | ForEach-Object { ($_ -split '\t')[0] } | Where-Object { $_ -notmatch '^emulator-' })
if ($phones.Count -eq 0) { Stop-Here 'телефон не виден. Подключите по USB, разблокируйте и разрешите отладку.' }
if ($phones.Count -gt 1) { Stop-Here 'подключено несколько телефонов, оставьте один.' }
$phone = $phones[0]
$pkg = 'io.github.dumahuch.pogodaapp'
if (((& $adb -s $phone shell pm path $pkg) -join '') -notmatch 'package:') { Stop-Here 'PogodaApp на телефоне не установлено.' }

function Demo([string]$what) { & $adb -s $phone shell "am broadcast -a com.android.systemui.demo -e command $what" 2>&1 | Out-Null }

function Shot([string]$name) {
  $file = Join-Path $out "$name.png"
  if (Test-Path $file) { Remove-Item $file -Force }
  & $adb -s $phone shell 'screencap -p /sdcard/pogoda_map.png' 2>&1 | Out-Null
  & $adb -s $phone pull /sdcard/pogoda_map.png $file 2>&1 | Out-Null
  & $adb -s $phone shell 'rm /sdcard/pogoda_map.png' 2>&1 | Out-Null
  if (-not (Test-Path $file)) { throw "снимок $name не получился" }
  Write-Host "  снято: $name"
}

# Что было до нас
$localeLine = (& $adb -s $phone shell cmd locale get-app-locales $pkg) -join ' '
$localeBefore = ''
if ($localeLine -match '\[(.*)\]') { $localeBefore = $Matches[1].Trim() }
$demoBefore = ([string](& $adb -s $phone shell settings get global sysui_demo_allowed)).Trim()

$ok = $false
try {
  & $adb -s $phone shell settings put global sysui_demo_allowed 1 2>&1 | Out-Null
  Demo 'enter'
  Demo 'clock -e hhmm 1200'
  Demo 'battery -e level 100 -e plugged false'
  Demo 'notifications -e visible false'
  Demo 'network -e wifi show -e level 4 -e fully true'
  Demo 'network -e mobile hide'

  Write-Host ''
  Write-Host 'Шаг 1. На телефоне: PogodaApp, нажмите название места и выберите Берлин'
  Write-Host '       (если его нет в списке, найдите и откройте через поиск). Останьтесь на «Главной».'
  Read-Host '       Когда экран загрузился, нажмите здесь Enter' | Out-Null
  Shot 'home'

  Write-Host ''
  Write-Host 'Шаг 2. Откройте вкладку «Карта», слой с облаками и дождём. Подвиньте карту так,'
  Write-Host '       чтобы был виден дождь. Дальше скрипт трижды сменит язык приложения.'
  Read-Host '       Когда готовы, нажмите Enter' | Out-Null
  foreach ($pair in @(@('ru', 'ru-RU'), @('de', 'de-DE'), @('en', 'en-US'))) {
    & $adb -s $phone shell cmd locale set-app-locales $pkg --locales $pair[1] 2>&1 | Out-Null
    Write-Host ''
    Write-Host "Язык $($pair[0]): дождитесь карты (если открылась другая вкладка, снова «Карта»), поправьте вид."
    Read-Host '       Нажмите Enter, и будет снимок' | Out-Null
    Shot "$($pair[0])-map"
  }
  $ok = $true
}
catch { Write-Host "ОШИБКА: $_" }
finally {
  if ($localeBefore) { & $adb -s $phone shell cmd locale set-app-locales $pkg --locales $localeBefore 2>&1 | Out-Null }
  else { & $adb -s $phone shell cmd locale set-app-locales $pkg 2>&1 | Out-Null }
  Demo 'exit'
  if ($demoBefore -eq 'null' -or $demoBefore -eq '') { & $adb -s $phone shell settings delete global sysui_demo_allowed 2>&1 | Out-Null }
  else { & $adb -s $phone shell settings put global sysui_demo_allowed $demoBefore 2>&1 | Out-Null }
  Write-Host ''
  Write-Host 'Язык приложения и строка состояния возвращены.'
}
if ($ok) { Write-Host 'РЕЗУЛЬТАТ: OK' } else { exit 1 }
