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
  b=$(grep -o "resource-id=\"com.francoflix.app:id/$1\"[^>]*bounds=\"\[[0-9]*,[0-9]*\]\[[0-9]*,[0-9]*\]\"" "$OUT/ui.xml" | head -1 | grep -o '\[[0-9]*,[0-9]*\]\[[0-9]*,[0-9]*\]' | tr -d '[]' | tr ',' ' ')
  set -- $b
  [ -n "$1" ] && adb shell input tap $(( ($1 + $3) / 2 )) $(( ($2 + $4) / 2 ))
}
# Navega con el control remoto: desde Reproducir baja a la fila de botones y elige el botón N (0 = Velocidad).
remote() {
  adb shell input keyevent KEYCODE_DPAD_DOWN KEYCODE_DPAD_DOWN KEYCODE_DPAD_LEFT KEYCODE_DPAD_LEFT KEYCODE_DPAD_LEFT KEYCODE_DPAD_LEFT KEYCODE_DPAD_LEFT
  for i in $(seq 1 "$1"); do adb shell input keyevent KEYCODE_DPAD_RIGHT; done
  sleep 1; shot "$2-foco"
  adb shell input keyevent KEYCODE_ENTER
}
open() {
  printf '%s\n' "am start -W -n com.francoflix.app/.PlayerActivity --es items '$1' --ei index 0 --es show '$2'" > cmd.sh
  adb push cmd.sh /data/local/tmp/cmd.sh >/dev/null
  adb shell sh /data/local/tmp/cmd.sh
}

# Videos de prueba generados acá (los sitios públicos bloquean a los servidores de GitHub).
# El emulador ve la computadora en 10.0.2.2.
command -v ffmpeg >/dev/null || { sudo apt-get update -qq && sudo apt-get install -y -qq ffmpeg >/dev/null; }
mkdir -p media
printf '1\n00:00:01,000 --> 00:00:30,000\nSubtítulo de prueba en español\n' > media/es.srt
printf '1\n00:00:01,000 --> 00:00:30,000\nTest subtitle in English\n' > media/en.srt
ffmpeg -loglevel error -y -f lavfi -i testsrc2=size=854x480:rate=24 -f lavfi -i sine=frequency=440 -t 90 \
  -c:v libx264 -preset ultrafast -pix_fmt yuv420p -c:a aac -movflags +faststart media/pelicula.mp4
ffmpeg -loglevel error -y -f lavfi -i testsrc=size=854x480:rate=24 -f lavfi -i sine=frequency=330 -f lavfi -i sine=frequency=660 -i media/en.srt -t 90 \
  -map 0:v -map 1:a -map 2:a -map 3:s -c:v libx264 -preset ultrafast -pix_fmt yuv420p -c:a aac -c:s srt \
  -metadata:s:a:0 language=spa -metadata:s:a:0 title="Español" -metadata:s:a:1 language=eng -metadata:s:a:1 title="Inglés" \
  -metadata:s:s:0 language=eng media/pelicula.mkv
ls -la media
python3 -m http.server 8000 -d media >/dev/null 2>&1 &
SERVER=$!
sleep 2
MP4='http://10.0.2.2:8000/pelicula.mp4'
MKV='http://10.0.2.2:8000/pelicula.mkv'
SRT='http://10.0.2.2:8000/es.srt'
adb shell wm size 960x540; adb shell wm density 160
HLS='https://test-streams.mux.dev/x36xhzz/x36xhzz.m3u8'

# 1) Película MP4
open "[{\"url\":\"$MP4\",\"title\":\"Big Buck Bunny\",\"subtitle\":\"2008 · 10 min\"}]" ''
sleep 6; shot 01-mp4-controles
sleep 12; shot 02-mp4-reproduciendo-a
sleep 3; shot 03-mp4-reproduciendo-b
adb shell input keyevent KEYCODE_DPAD_CENTER; sleep 1; shot 04-mp4-pausa
remote 0 05; sleep 1; shot 05-panel-velocidad
adb shell input keyevent KEYCODE_BACK; sleep 1
adb shell input keyevent KEYCODE_BACK; sleep 1
adb shell input keyevent KEYCODE_BACK; sleep 1
adb shell input keyevent KEYCODE_BACK; sleep 2

# 1b) Película MKV
open "[{\"url\":\"$MKV\",\"title\":\"Película MKV\",\"subtitle\":\"2 audios y subtítulos\",\"subtitles\":[{\"url\":\"$SRT\",\"label\":\"Español\",\"lang\":\"es\"}]}]" ''
sleep 12; shot 10-mkv-a; sleep 3; shot 11-mkv-b
adb shell input keyevent KEYCODE_DPAD_CENTER; sleep 1
remote 2 12; sleep 1; shot 12-mkv-pistas
adb shell input keyevent KEYCODE_BACK; sleep 1; adb shell input keyevent KEYCODE_BACK; sleep 2

# 2) Serie (HLS) con episodios
open "[{\"url\":\"$HLS\",\"title\":\"El comienzo\",\"episodeLabel\":\"T1:E1\",\"season\":1,\"episode\":1},{\"url\":\"$MP4\",\"title\":\"La aventura\",\"episodeLabel\":\"T1:E2\",\"season\":1,\"episode\":2}]" 'Serie de prueba'
sleep 15; adb shell input keyevent KEYCODE_DPAD_UP; sleep 1; shot 07-hls-serie
adb shell input keyevent KEYCODE_DPAD_CENTER; sleep 1
remote 2 08; sleep 1; shot 08-panel-episodios
adb shell input keyevent KEYCODE_BACK; sleep 1


adb logcat -d > "$OUT/logcat.txt"
grep -iE -A 12 "ExoPlaybackException|FATAL EXCEPTION" "$OUT/logcat.txt" | head -80 > "$OUT/errores.txt"
cmp -s "$OUT/10-mkv-a.png" "$OUT/11-mkv-b.png" && echo "ATENCIÓN: MKV no avanza" | tee -a "$OUT/errores.txt" || echo "OK: MKV avanza" | tee -a "$OUT/errores.txt"
cmp -s "$OUT/02-mp4-reproduciendo-a.png" "$OUT/03-mp4-reproduciendo-b.png" && echo "ATENCIÓN: la imagen no cambió (¿no reproduce?)" | tee -a "$OUT/errores.txt" || echo "OK: el video avanza" | tee -a "$OUT/errores.txt"
cat "$OUT/errores.txt"
# Capturas reducidas dentro del registro (para revisarlas sin descargar el artefacto).
set +x
for f in "$OUT"/*.png; do
  echo "==IMG $(basename "$f")"; base64 -w0 "$f"; echo; echo "==END"
done
kill $SERVER 2>/dev/null
exit 0
