#!/bin/sh
# R2 agente H: capturas do APK eval -Pemu no AVD os308_t3_71 (SIMULADO; sem banco real). Uso (Git Bash, na raiz do repo):
#   scripts/avd_r2_fixtures.sh build            # APK eval + androidTest (-Pemu)
#   scripts/avd_r2_fixtures.sh boot             # sobe o AVD (-no-window, porta 5676)
#   scripts/avd_r2_fixtures.sh run [caso ...]   # instala, captura (sem args = todos os R2-*), confere cleanup
#   scripts/avd_r2_fixtures.sh compose          # lado a lado V2 x Classico (Python/Pillow)
#   scripts/avd_r2_fixtures.sh stop             # fecha o emulador 5676
# So emulator-5676. Nunca adb connect / IP de rede.
ROOT=$(cd "$(dirname "$0")/.." && pwd)
OUT="$ROOT/diagnostics/avd_r2_fixtures"
SDK="${LOCALAPPDATA:-$HOME/AppData/Local}/Android/Sdk"
ADB="$SDK/platform-tools/adb.exe"; EMU="$SDK/emulator/emulator.exe"
S="-s emulator-5676"
PKG=br.os308.shell.eval; TEST=br.os308.shell.eval.test
RUNNER=$TEST/br.os308.shell.visual.Visual25Instrumentation
APK="$ROOT/android/app/build/outputs/apk/eval/debug/app-eval-debug.apk"
TAPK="$ROOT/android/app/build/outputs/apk/androidTest/eval/debug/app-eval-debug-androidTest.apk"
CASES="R2-01-home-v2-noite-cheia R2-02-home-classico-noite-cheia R2-03-home-v2-dia-cheia R2-04-home-v2-vazio R2-05-eco-plus R2-06-eco-normal R2-07-eco-alto-consumo R2-08-eco-sem-referencia R2-09-eco-marcha-lenta R2-10-eco-stale R2-11-7d-kml R2-12-7d-l100-barra R2-13-carro R2-14-motor R2-15-midia R2-16-ajustes R2-17-cmdstatus R2-18-7d-l100-rolado R2-19-7d-kml-rolado"
a() { "$ADB" $S "$@"; }
mkdir -p "$OUT"
case "$1" in
build)
  cd "$ROOT/android" && JAVA_HOME="${JAVA_HOME:-C:\\Program Files\\Eclipse Adoptium\\jdk-17.0.20.101-hotspot}" \
    ./gradlew.bat --no-watch-fs assembleEvalDebug :app:assembleEvalDebugAndroidTest -Pemu ;;
boot)
  "$EMU" -avd os308_t3_71 -port 5676 -no-window -no-audio -no-boot-anim -no-snapshot-save -gpu swiftshader_indirect > "$OUT/emulator.log" 2>&1 &
  echo "aguarde: $ADB $S shell getprop sys.boot_completed == 1" ;;
run)
  shift; [ $# -gt 0 ] && CASES="$*"
  [ "$(a shell getprop ro.kernel.qemu | tr -d '\r')" = 1 ] || { echo "ABORTADO: alvo nao e emulador"; exit 2; }
  echo "tela: $(a shell wm size | tr -d '\r') $(a shell wm density | tr -d '\r') api=$(a shell getprop ro.build.version.sdk | tr -d '\r')"
  sha256sum "$APK" "$TAPK" | tee "$OUT/apk_sha256.txt"
  a install -r "$APK" | tail -1; a install -r "$TAPK" | tail -1
  fails=0
  for c in $CASES; do
    shot=$(printf '%s' "$c" | md5sum | cut -c1-32)
    a shell am force-stop $PKG
    a shell am instrument -w -e case "$c" -e shot "$shot" $RUNNER > "$OUT/$c.log" 2>&1
    a exec-out run-as $PKG cat cache/v4-visual-$shot.png > "$OUT/$c.png" 2> /dev/null
    if grep -q "V4VISUAL fails=0" "$OUT/$c.log" && [ -s "$OUT/$c.png" ]; then echo "OK   $c"; else echo "FALHA $c"; rm -f "$OUT/$c.png"; fails=$((fails+1)); fi
    a shell run-as $PKG rm -f cache/v4-visual-$shot.png
  done
  a shell am force-stop $PKG
  a shell am instrument -w -e case cleanup $RUNNER > "$OUT/cleanup.log" 2>&1; grep -E "V4VISUAL|FAIL" "$OUT/cleanup.log" | head -3
  echo "residuo cache: [$(a shell run-as $PKG ls cache | tr -d "\r" | grep -E "v4_visual_trip" | tr "\n" " ")]"
  echo "residuo prefs backup: $(a shell run-as $PKG cat shared_prefs/v4_visual_theme_backup.xml 2>&1 | tr -d '\r' | head -c 120)"
  echo "falhas: $fails" ;;
compose)
  python "$ROOT/scripts/avd_r2_compose.py" "$OUT" ;;
stop)
  a emu kill ;;
*) sed -n 2,9p "$0" ;;
esac
