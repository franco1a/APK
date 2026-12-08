#!/bin/bash
# Prueba del reproductor nativo en un emulador Android (GitHub Actions).
# Abre videos MP4 y HLS de prueba públicos y guarda capturas de pantalla en ci-shots/.
set -x
OUT=ci-shots
mkdir -p "$OUT"
adb wait-for-device
adb install -r FrancoFlix.apk || exit 1
adb logcat -c

shot() { adb exec-out screencap -p > "$OUT/$1.png"; }
tapText() {
  adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1
  adb pull /sdcard/ui.xml "$OUT/ui.xml" >/dev/null 2>&1
  b=$(grep -o "text=\"$1\"[^>]*bounds=\"\[[0-9]*,[0-9]*\]\[[0-9]*,[0-9]*\]\"" "$OUT/ui.xml" | head -1 | grep -o '\[[0-9]*,[0-9]*\]\[[0-9]*,[0-9]*\]' | tr -d '[]' | tr ',' ' ')
  set -- $b
  [ -n "$1" ] && adb shell input tap $(( ($1 + $3) / 2 )) $(( ($2 + $4) / 2 ))
}
open() {
  printf '%s\n' "am start -W -n com.francoflix.app/.PlayerActivity --es items '$1' --ei index 0 --es show '$2'" > cmd.sh
  adb push cmd.sh /data/local/tmp/cmd.sh >/dev/null
  adb shell sh /data/local/tmp/cmd.sh
}

MP4='https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/BigBuckBunny.mp4'
HLS='https://test-streams.mux.dev/x36xhzz/x36xhzz.m3u8'

# 1) Película MP4
open "[{\"url\":\"$MP4\",\"title\":\"Big Buck Bunny\",\"subtitle\":\"2008 · 10 min\"}]" ''
sleep 6; shot 01-mp4-controles
sleep 12; shot 02-mp4-reproduciendo-a
sleep 3; shot 03-mp4-reproduciendo-b
adb shell input keyevent KEYCODE_DPAD_CENTER; sleep 1; shot 04-mp4-pausa
tapText 'Velocidad (1x)'; sleep 1; shot 05-panel-velocidad
adb shell input keyevent KEYCODE_BACK; sleep 1
tapText 'Audio y subtítulos'; sleep 1; shot 06-panel-audio
adb shell input keyevent KEYCODE_BACK; sleep 1
adb shell input keyevent KEYCODE_BACK; sleep 1
adb shell input keyevent KEYCODE_BACK; sleep 2

# 2) Serie (HLS) con episodios
open "[{\"url\":\"$HLS\",\"title\":\"El comienzo\",\"episodeLabel\":\"T1:E1\",\"season\":1,\"episode\":1},{\"url\":\"$MP4\",\"title\":\"La aventura\",\"episodeLabel\":\"T1:E2\",\"season\":1,\"episode\":2}]" 'Serie de prueba'
sleep 15; adb shell input keyevent KEYCODE_DPAD_UP; sleep 1; shot 07-hls-serie
tapText 'Episodios'; sleep 1; shot 08-panel-episodios
adb shell input keyevent KEYCODE_BACK; sleep 1
tapText 'Bloquear'; sleep 1; shot 09-bloqueado

adb logcat -d > "$OUT/logcat.txt"
grep -iE -A 12 "ExoPlaybackException|FATAL EXCEPTION" "$OUT/logcat.txt" | head -80 > "$OUT/errores.txt"
cmp -s "$OUT/02-mp4-reproduciendo-a.png" "$OUT/03-mp4-reproduciendo-b.png" && echo "ATENCIÓN: la imagen no cambió (¿no reproduce?)" | tee -a "$OUT/errores.txt" || echo "OK: el video avanza" | tee -a "$OUT/errores.txt"
cat "$OUT/errores.txt"
# Capturas reducidas dentro del registro (para revisarlas sin descargar el artefacto).
set +x
for f in "$OUT"/*.png; do
  convert "$f" -resize 640x640 -quality 70 /tmp/s.jpg 2>/dev/null || continue
  echo "==IMG $(basename "$f")"; base64 -w0 /tmp/s.jpg; echo; echo "==END"
done
exit 0
