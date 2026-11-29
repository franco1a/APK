# TVLoader

App propia para **Android TV, Google TV, Fire TV Stick y celulares** (Android 5.0 o superior):
escribe una dirección, navega, descarga archivos e instala APKs, todo con el control remoto.

## Qué hace

- **Códigos numéricos**: escribe el mismo código que usarías en Downloader (por ejemplo
  `28907`) y TVLoader lo resuelve con el acortador público `aftv.news`, saltándose la cuenta
  regresiva: si el código apunta a un archivo lo descarga, si apunta a una página la abre.
  También funcionan `aftv.news/12345` y los enlaces a códigos dentro de páginas web.
  Los últimos códigos usados aparecen como botones en el inicio.
- **Barra de direcciones** grande en la pantalla de inicio. Si el enlace es un archivo
  (`.apk`, `.zip`, `.mp4`…) lo descarga; si es una página, la abre en el navegador; si es
  texto, lo busca en Google.
- **Navegador integrado** con **cursor para control remoto**: flechas mueven el cursor,
  OK hace clic, al llegar al borde la página se desplaza. ⏪/⏩ (o canal ±) avanzan página
  por página; ≡ abre el menú. En celulares el cursor viene apagado y se usa el táctil.
- **Descargas** con progreso, velocidad y tamaño; siguen en segundo plano si sales.
  Los enlaces de Dropbox y Google Drive se convierten solos a descarga directa.
- **Instalación de APKs** con el instalador del sistema (se abre solo al terminar, se
  puede desactivar). Si falta el permiso de "apps desconocidas", la app explica dónde
  activarlo y abre los ajustes.
- **Mis archivos**: instalar, abrir, abrir la app ya instalada, desinstalar o borrar.
- **Favoritos** (★ en el navegador) y **recientes** en la pantalla de inicio.
- Video a pantalla completa, modo escritorio, zoom, borrar cookies/caché.
- Aparece en el lanzador de Android TV / Google TV / Fire TV (con banner) y en el de celular.

## Descargar el APK

Cada push compila la app en GitHub Actions y publica `TVLoader.apk` en
**Releases** del repositorio (también queda como artefacto de la ejecución).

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
