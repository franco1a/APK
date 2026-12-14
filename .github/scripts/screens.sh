#!/usr/bin/env bash
# Instala la app en un emulador de Android TV, la maneja con teclas del control y toma capturas.
set -u
mkdir -p shots
PKG=com.franco.tvloader
shot() { sleep "${2:-2}"; adb exec-out screencap -p > "shots/$1.png"; echo "captura $1"; }
key() { for k in "$@"; do adb shell input keyevent "$k"; sleep 0.35; done; }

adb install -r out/TVLoader.apk
adb shell settings put global window_animation_scale 1
adb shell am start -n $PKG/.MainActivity
shot 01_inicio 7

# Escribir el código 28907 con los números del control
key KEYCODE_2 KEYCODE_8 KEYCODE_9 KEYCODE_0 KEYCODE_7
shot 02_codigo_escrito 1

# Ir al botón "Ir" (desde la tecla 1: abajo x3, derecha x2) y pulsar OK
key KEYCODE_DPAD_DOWN KEYCODE_DPAD_DOWN KEYCODE_DPAD_DOWN KEYCODE_DPAD_RIGHT KEYCODE_DPAD_RIGHT
shot 03_foco_en_ir 1
key KEYCODE_DPAD_CENTER
shot 04_buscando_codigo 0.6
shot 05_navegador 9
# Mover el cursor un poco y mostrar dónde está
key KEYCODE_DPAD_RIGHT KEYCODE_DPAD_DOWN
shot 05b_cursor_centro 1

# Mover el cursor hacia la barra superior para ver la ayuda del botón
for i in $(seq 1 14); do adb shell input keyevent KEYCODE_DPAD_UP; done
shot 06_cursor_barra 1
key KEYCODE_MENU
shot 06b_menu_navegador 1
key KEYCODE_BACK

# Atrás -> vuelve al inicio de la app
key KEYCODE_BACK
shot 07_vuelta_inicio 2

# Menú lateral -> Mis archivos
key KEYCODE_DPAD_LEFT KEYCODE_DPAD_LEFT KEYCODE_DPAD_LEFT KEYCODE_DPAD_LEFT
shot 08_menu_lateral 1
key KEYCODE_DPAD_DOWN KEYCODE_DPAD_DOWN KEYCODE_DPAD_CENTER
shot 09_archivos_vacio 2

# Descargar un APK real (F-Droid) como si viniera de un enlace
adb shell am start -a android.intent.action.VIEW -d "https://f-droid.org/F-Droid.apk" -n $PKG/.MainActivity
shot 10_descargando 3
shot 11_descarga_lista 20

# Conceder el permiso (Android cierra la app) y volver: debe retomar la instalación sola
adb shell appops set $PKG REQUEST_INSTALL_PACKAGES allow
sleep 2
adb shell am start -n $PKG/.MainActivity
shot 12_retoma_instalacion 6
key KEYCODE_BACK
sleep 2
adb shell am start -n $PKG/.MainActivity
sleep 3
key KEYCODE_DPAD_LEFT KEYCODE_DPAD_LEFT KEYCODE_DPAD_LEFT KEYCODE_DPAD_LEFT KEYCODE_DPAD_DOWN KEYCODE_DPAD_DOWN KEYCODE_DPAD_CENTER
shot 12b_archivos_con_apk 2
key KEYCODE_DPAD_CENTER
shot 13_opciones_archivo 2
key KEYCODE_BACK

# Favoritos y Ajustes
key KEYCODE_DPAD_LEFT KEYCODE_DPAD_DOWN KEYCODE_DPAD_CENTER
shot 14_favoritos 2
key KEYCODE_DPAD_LEFT KEYCODE_DPAD_DOWN KEYCODE_DPAD_CENTER
shot 15_ajustes 2
# Buscar actualizaciones (sin versión oficial publicada: debe decir que está al día)
adb shell am start -n $PKG/.MainActivity --ez check_update true
shot 15b_buscar_actualizacion 6
key KEYCODE_BACK
# Descarga en curso (archivo grande) para ver la barra de progreso
adb shell am start -a android.intent.action.VIEW -d "https://proof.ovh.net/files/100Mb.dat" -n $PKG/.MainActivity
shot 16_progreso 6
# Enlace de MediaFire (página de descarga) -> debe descargar el archivo real
adb shell am start -a android.intent.action.VIEW -d "https://www.mediafire.com/file/ipnyzofjcwri357/test-10mb.bin/file" -n $PKG/.MainActivity
shot 17_mediafire_descargando 4
shot 18_mediafire_listo 25
# Código propio del acortador (04451) con la instalación automática activada
adb logcat -c || true
adb shell am start -n $PKG/.MainActivity --es open 04451
shot 19_codigo_propio 5
shot 19_codigo_propio_1 10
# Pulsar "Continuar" en la página (como lo haría la persona) y seguir la descarga
adb shell input tap 960 906
shot 19_codigo_propio_2 3
# Botón naranja "Ver video de 20s para desbloquear descarga"
adb shell input tap 960 1012
for n in 3 4 5; do shot 19_codigo_propio_$n 10; done
# Tras el video, pulsar donde aparezca el botón de descarga (se prueban las dos posiciones)
adb shell input tap 960 1012
shot 19_codigo_propio_6 4
adb shell input tap 960 906
for n in 7 8 9 10 11 12 13 14; do shot 19_codigo_propio_$n 15; done
adb logcat -d -v time -s TVLoader:V AndroidRuntime:E ActivityManager:W chromium:I > shots/logcat_codigo.txt || true
adb logcat -d -v time | tail -n 400 > shots/logcat_cola.txt || true
adb shell ls -la /sdcard/Android/data/$PKG/files/ /sdcard/Android/data/$PKG/files/Download/ >> shots/logcat_codigo.txt 2>&1 || true
adb logcat -d -s AndroidRuntime:E > shots/crashes.txt || true
echo "listo"
