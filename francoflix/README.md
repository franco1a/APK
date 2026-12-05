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

1. Abrí `http://localhost:3001/#/panel` y creá la contraseña del administrador (solo la primera vez).
2. En **Cuentas y códigos**, creá una cuenta: te da un código tipo `ABCD-EFGH`.
3. En **Repositorios**, agregá tu repositorio (URL de un JSON o pegando el contenido).
4. Abrí `http://localhost:3001/`, ingresá el código y vas a ver el catálogo.

Durante el desarrollo: `npm run dev:server` en una terminal y `npm run dev` en otra (Vite manda `/api` al servidor).

Variables opcionales: `PORT` (por defecto 3001) y `DATA_DIR` (carpeta donde se guarda `db.json`; por defecto `server/data/`).
Hacé copia de seguridad de esa carpeta: ahí están las cuentas, los repositorios y la contraseña (cifrada).

## Repositorios

FrancoFlix usa un formato JSON propio, explicado en [docs/FORMATO-REPOSITORIO.md](docs/FORMATO-REPOSITORIO.md),
con un ejemplo en [docs/repo-ejemplo.json](docs/repo-ejemplo.json). No es compatible con extensiones ni plugins de otras apps.

Agregá solamente contenido que tengas derecho a distribuir.

## Seguridad

- La contraseña del administrador se guarda cifrada (scrypt) y las sesiones son tokens aleatorios guardados como hash.
- Los intentos de ingreso están limitados (10 cada 10 minutos por IP).
- Para usarla fuera de tu casa, poné el servidor detrás de HTTPS.
