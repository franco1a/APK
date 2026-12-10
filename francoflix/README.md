# FrancoFlix

Aplicación de streaming con estilo inspirado en Netflix, en **React + Vite**, con un **servidor Node (Express)** y un **panel de control**.

La app viene **vacía**: el contenido aparece cuando el administrador agrega un repositorio desde el panel.
Para entrar a la app hace falta un **código** que se crea en el panel.

## Partes

| Parte | Dirección | Para qué |
|-------|-----------|----------|
| App | `/` | Ingreso con código, portada, filas por género y repositorio, buscador, Mi lista, Seguir viendo, series con temporadas y episodios, reproductor (MP4, WebM y HLS `.m3u8`). |
| Panel de control | `/#/panel` | Contraseña de administrador, repositorios (agregar por URL o pegando el JSON, actualizar, ocultar, eliminar, ver títulos), cuentas y códigos (crear, vencimiento, desactivar, código nuevo, cerrar sesiones). |
| API | `/api/...` | La usan la app y el panel. |

## Cómo correrla

```bash
cd francoflix
npm install
npm run build     # arma la web en dist/
npm start         # servidor en http://localhost:3001
```

1. Abrí `http://localhost:3001/#/panel` ingresá la dirección del servidor, el usuario y la contraseña del administrador (la primera vez los creás). Si olvidás el acceso, creá un archivo vacío `reset.txt` en la carpeta de datos (`api/data` en PHP) y el panel te deja crear usuario y contraseña nuevos sin borrar cuentas ni repositorios.
2. En **Cuentas y códigos**, creá una cuenta: te da un código tipo `ABCD-EFGH`.
3. En **Repositorios**, agregá tu repositorio (URL de un JSON o pegando el contenido).
4. Abrí `http://localhost:3001/`, ingresá el código y vas a ver el catálogo.

Durante el desarrollo: `npm run dev:server` en una terminal y `npm run dev` en otra (Vite manda `/api` al servidor).

Variables opcionales: `PORT` (por defecto 3001) y `DATA_DIR` (carpeta donde se guarda `db.json`; por defecto `server/data/`).
Hacé copia de seguridad de esa carpeta: ahí están las cuentas, los repositorios y la contraseña (cifrada).

## Subirla a un hosting (PHP) — sin Node

Para hostings comunes (cPanel, `public_html`, `htdocs`) hay una versión del servidor en **PHP** (`php/api/index.php`)
con exactamente las mismas funciones. Armá el zip con:

```bash
./scripts/build-hosting-zip.sh     # genera FrancoFlix-hosting.zip
```

Subí la carpeta `francoflix` del zip a `public_html` y abrí `https://tu-dominio/francoflix/#/panel`.
Requisitos: PHP 7.4 o superior (con cURL para agregar repositorios por URL) y permiso de escritura en `api/data`.
Las instrucciones paso a paso están en `LEEME.txt` dentro del zip. GitHub Actions también publica el zip en Releases.

## App para Android, Android TV, Google TV y Fire TV

GitHub Actions compila el APK en cada cambio (`.github/workflows/francoflix-android.yml`) y lo publica con un enlace fijo:

`https://github.com/franco1a/APK/releases/download/francoflix-latest/FrancoFlix.apk`

**Celulares y tablets Android:** abrí el enlace en el navegador, descargá el APK y aceptá "Instalar apps de origen desconocido".

**Fire TV / Fire Stick:** Configuración → Mi Fire TV → Opciones para desarrolladores → activá "Apps de origen desconocido".
Instalá la app **Downloader** desde la tienda de Amazon, escribí el enlace de arriba e instalá.

**Android TV / Google TV:** instalá **Downloader** desde Google Play, permitile instalar apps desconocidas
(Configuración → Apps → Seguridad y restricciones → Fuentes desconocidas), escribí el enlace e instalá.
La app aparece en el menú de apps del televisor con su banner.

**Primer inicio en la app:** solo se ingresa el código de la cuenta. La dirección del servidor va incluida y oculta
(`http://francotv.lat/francoflix`). Para cambiarla, en GitHub → Settings → Secrets and variables → Actions → **Variables**
creá `FF_SERVER` con la nueva dirección (ej.: `https://otro-dominio.com/francoflix`) y volvé a compilar.
En una compilación local: `VITE_FF_SERVER=https://... npm run build`.

### Control remoto
| Botón | Acción |
|-------|--------|
| Flechas | Moverse entre menús, títulos y botones |
| OK / Enter | Abrir / elegir |
| Atrás | Cerrar ficha o reproductor, volver a Inicio, salir de la app |
| En el reproductor: ← → | Retroceder / adelantar 10 s |
| ⏯ ⏪ ⏩ | Pausa/reproducir, retroceder/adelantar 30 s |

### Compilar el APK en tu compu (opcional)
Necesitás Android Studio (o el SDK de Android) y Java 21:
```bash
npm run build && npx cap sync android
cd android && ./gradlew assembleDebug    # app/build/outputs/apk/debug/app-debug.apk
```

### Firma para actualizar sin desinstalar
Sin configurar nada, se compila una versión *debug*: cada compilación tiene otra firma y para actualizar hay que desinstalar la anterior.
Para que las actualizaciones se instalen encima, creá una clave una sola vez:
```bash
keytool -genkeypair -v -keystore francoflix.keystore -alias francoflix -keyalg RSA -keysize 2048 -validity 10000
base64 -w0 francoflix.keystore
```
y cargá en GitHub → Settings → Secrets and variables → Actions: `ANDROID_KEYSTORE_BASE64` (el texto base64),
`ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS` (`francoflix`) y `ANDROID_KEY_PASSWORD`. Guardá el archivo `.keystore` en un lugar seguro y no lo subas al repositorio.

Los íconos, el banner de TV y la pantalla de inicio se generan con `python3 scripts/android-assets.py`.

## Repositorios

Se pueden agregar en formato **JSON de FrancoFlix** o como **listas M3U/M3U8** (por URL, pegando el contenido o subiendo el archivo). La app es solo de **películas y series**: los canales en vivo de una lista M3U se descartan automáticamente.

**Reproductor**: en el APK se usa un reproductor nativo (ExoPlayer/Media3) que reproduce MP4, MKV, WebM, AVI, HLS (m3u8) y DASH, con controles estilo streaming: volver, −10 s / pausa / +10 s, barra con tiempo restante, Velocidad, Bloquear, Episodios, Audio y subtítulos y Siguiente episodio (con cuenta regresiva). En el navegador se usa un reproductor web con los mismos controles (el navegador no reproduce MKV ni audio AC3).
Prueba de conexión del servidor: `api/index.php?r=/ping`.

FrancoFlix usa un formato JSON propio, explicado en [docs/FORMATO-REPOSITORIO.md](docs/FORMATO-REPOSITORIO.md),
con un ejemplo en [docs/repo-ejemplo.json](docs/repo-ejemplo.json). No es compatible con extensiones ni plugins de otras apps:
si se agrega un repositorio de extensiones de CloudStream (`pluginLists`, `.cs3`), el panel muestra un aviso.

Agregá solamente contenido que tengas derecho a distribuir.

## Seguridad

- La contraseña del administrador se guarda cifrada (scrypt) y las sesiones son tokens aleatorios guardados como hash.
- Los intentos de ingreso están limitados (10 cada 10 minutos por IP).
- Para usarla fuera de tu casa, poné el servidor detrás de HTTPS.
