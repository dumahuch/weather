#!/usr/bin/env bash
# Снимает экраны для README и магазинов (StoreShots.kt) в app/build/launch. Нужны Linux, libfaketime
# (apt-get install faketime), Android SDK и Pillow. В конце запускает compose.py.
# Идёт долго (полчаса и больше). «Карту» снимает с телефона map-shots.bat; её снимки класть в store/phone.
set -euo pipefail
cd "$(dirname "$0")/.."
lib=$(echo /usr/lib/*/faketime/libfaketime.so.1)
[ -f "$lib" ] || { echo "нет libfaketime: apt-get install faketime" >&2; exit 1; }
shoot() {
  STORE_SCENE="$1" STORE_CLOCK="@$2" STORE_FAKETIME="$lib" LC_ALL=C.UTF-8 \
    ./gradlew :app:testDebugUnitTest --tests '*launch.StoreShots' --rerun --no-configuration-cache -q
}
shoot rain "2026-04-16 09:20:00"
shoot sunset "2026-04-16 19:52:00"
shoot snow "2026-01-15 21:20:00"
shoot day "2026-04-16 17:30:00"
python3 store/compose.py
