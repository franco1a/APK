# TVLoader

App propia para **Android TV, Google TV, Fire TV Stick y celulares** (Android 5.0 o superior):
escribe una dirección, navega, descarga archivos e instala APKs, todo con el control remoto.

## Qué hace

Todo ocurre dentro de una sola pantalla con cinco secciones (Inicio, Navegador, Mis
archivos, Favoritos, Ajustes), pensada para el control remoto: cada elemento con foco
crece, se ilumina y nunca se pierde el foco.

La app se adapta al tamaño de la pantalla y a la orientación:

| Pantalla | Navegación | Inicio |
|---|---|---|
| TV / tablet grande (≥ 900dp) | Menú lateral completo | Dos columnas |
| Tablet / celular en horizontal (600–899dp) | Menú lateral de íconos | Dos columnas |
| Celular en vertical (< 600dp) | Barra inferior | Una columna |

Al girar el aparato se conserva la sección, el código escrito, la página abierta y la descarga en curso.

- **Inicio con teclado numérico**: escribe el mismo código que usarías en Downloader
  (por ejemplo `28907`) con el teclado en pantalla o con los números del control, y pulsa
  **Ir**. TVLoader lo resuelve con el acortador público `aftv.news` (sin la cuenta
  regresiva): si apunta a un archivo lo descarga, si apunta a una página la abre en el
  navegador integrado. Atrás desde esa página vuelve al inicio de la app.
  También hay una barra para escribir direcciones, los últimos códigos usados y tus favoritos.
- **Navegador integrado** con **cursor para control remoto**: flechas mueven el cursor (al
  mantenerlas acelera), OK hace clic, en los bordes la página se desplaza, ⏪/⏩ pasan
  página, ≡ abre las opciones. Al pasar por los botones de la barra se muestra qué hace
  cada uno. En celulares el cursor viene apagado y se usa el táctil.
- **Descargas** en una ventana dentro de la app con progreso, velocidad y tamaño; pueden
  seguir en segundo plano (el menú lateral muestra el porcentaje). Dropbox y Google Drive
  se convierten solos a descarga directa.
- **Instalación de APKs** con el instalador del sistema, automática al terminar. Si falta
  el permiso de "apps desconocidas", la app explica dónde activarlo; al volver con el
  permiso concedido, la instalación continúa sola.
- **Mis archivos**: instalar, abrir la app, desinstalar o eliminar.
- **Ajustes** con interruptores grandes; errores y avisos en español.

## Acortador de códigos propios

Página: **https://franco1a.github.io/APK/** (archivo `docs/index.html`).

Pegas un enlace y te da un código que empieza por **0** (por ejemplo `04827`) para escribir en TVLoader.
Los códigos se guardan en `docs/codes.json` de esta rama y la app los lee al momento. Como los códigos de
Downloader nunca empiezan por 0, no chocan entre sí. También sirve como enlace corto en cualquier
navegador: `https://franco1a.github.io/APK/?c=04827`.

Activarla (una sola vez): **Settings → Pages → Build and deployment → Source: Deploy from a branch →
Branch: `ccr-f7ccd071-sk9k2e` / carpeta `/docs` → Save**. Para crear códigos, la página pide una clave de
GitHub (fine-grained token con *Contents: Read and write* solo para `franco1a/APK`), que se guarda en tu navegador.

## Descargar el APK

Cada push compila la app en GitHub Actions, ejecuta las pruebas (incluida una contra el
servicio real de códigos), publica `TVLoader.apk` en **Releases** y, en un emulador de
Android TV 1080p, maneja la app con teclas del control y sube capturas de pantalla a la
misma versión.

## Enviar una actualización a las apps instaladas

Las compilaciones automáticas de cada cambio son **de prueba** y no avisan a nadie.
Cuando quieras enviar una versión a todos los aparatos con TVLoader:

1. En GitHub: **Releases → Draft a new release**, crea una etiqueta nueva como `v1.1`,
   en **Target** elige la rama `ccr-f7ccd071-sk9k2e` (mientras el código no esté en `main`),
   escribe las novedades y pulsa **Publish release**. Un flujo automático compila el APK
   y lo adjunta en un par de minutos.
2. Se publica como versión oficial en **Releases**.
3. Cada TVLoader instalado lo detecta al abrirse (o en **Ajustes → Buscar actualizaciones**),
   muestra "Nueva versión disponible" con las novedades y, al pulsar **Actualizar ahora**,
   descarga el APK y lo instala encima de la versión anterior. Favoritos y ajustes se conservan.

Todas las versiones se firman con la misma llave, por eso se reemplazan sin desinstalar.

## Instalarla por primera vez

- **Celular:** descarga `TVLoader.apk` desde Releases y ábrelo (permite "instalar apps desconocidas").
- **Fire TV / Google TV:** activa *Opciones para desarrolladores → Depuración ADB*, y desde
  un PC: `adb connect IP_DEL_TV` y `adb install TVLoader.apk`. También puedes enviarlo con
  una app tipo "Send Files to TV" o desde una memoria USB con un explorador de archivos.

Después, la propia app puede descargar e instalar sus actualizaciones (y cualquier otro APK).

## Compilar localmente

Requiere Android SDK (API 35) y JDK 17:

```
./gradlew assembleRelease
```

La app se firma con `keystore/tvloader.jks` (contraseña `tvloader`) para que cada
versión nueva se instale encima de la anterior. Es una llave de uso personal: si el
repositorio es público, cualquiera podría firmar apps "como" TVLoader; cámbiala si eso importa.
