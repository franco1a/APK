#!/usr/bin/env bash
# Capturas en celular / tablet, en vertical y horizontal. $1 = nombre del dispositivo.
set -u
DEV="$1"
mkdir -p shots
PKG=com.franco.tvloader
shot() { sleep "${2:-2}"; adb exec-out screencap -p > "shots/${DEV}_$1.png"; echo "captura ${DEV}_$1"; }
go() { adb shell am start -n $PKG/.MainActivity "$@" > /dev/null; }

adb install -r out/TVLoader.apk
adb shell settings put system accelerometer_rotation 0
for rot in 0 1; do
  O=$([ $rot = 0 ] && echo vertical || echo horizontal)
  adb shell settings put system user_rotation $rot
  # El emulador de celular ignora user_rotation: lo giramos como si se girara el aparato.
  if [ "$DEV" = celular ] && [ $rot = 1 ]; then adb emu rotate; fi
  sleep 3
  go --es panel home;                 shot "${O}_1_inicio" 6
  adb shell input swipe 500 1400 500 500 300; shot "${O}_1b_inicio_abajo" 1
  go --es open 28907;                 shot "${O}_2_navegador" 10
  adb shell input keyevent KEYCODE_MENU; shot "${O}_3_menu" 2
  adb shell input keyevent KEYCODE_BACK
  go --es open "https://proof.ovh.net/files/10Mb.dat"; shot "${O}_4_descarga" 6
  adb shell input keyevent KEYCODE_BACK
  go --es panel files;                shot "${O}_5_archivos" 3
  go --es panel favorites;            shot "${O}_6_favoritos" 2
  go --es panel settings;             shot "${O}_7_ajustes" 2
done
adb logcat -d -s AndroidRuntime:E > "shots/${DEV}_crashes.txt" || true
