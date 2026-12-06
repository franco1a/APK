# Formato de repositorio de FrancoFlix

Un repositorio es un archivo **JSON** (publicado en una URL o pegado en el panel) con esta forma:

```json
{
  "name": "Nombre del repositorio",
  "description": "Opcional",
  "items": [ ...títulos... ]
}
```

## Título (película)

| Campo         | Obligatorio | Descripción |
|---------------|-------------|-------------|
| `title`       | sí | Nombre del título. |
| `video`       | sí (si no hay `episodes`) | URL del video: `.mp4`, `.webm` o lista HLS `.m3u8`. |
| `id`          | no | Identificador fijo (si no, se genera desde el título). Conviene ponerlo para que "Mi lista" no se pierda al actualizar. |
| `type`        | no | `"movie"` o `"series"`. |
| `year`        | no | Año, número. |
| `age`         | no | Clasificación: `"ATP"`, `"13+"`, `"16+"`, `"18+"`. |
| `duration`    | no | Texto libre, ej. `"1 h 45 min"`. |
| `genres`      | no | Lista de géneros. Cada género arma una fila en la app. |
| `description` | no | Sinopsis. |
| `poster`      | no | URL de imagen vertical (2:3). |
| `backdrop`    | no | URL de imagen horizontal (16:9) para la portada. |
| `trailer`     | no | URL `.mp4` que se reproduce sin sonido en la portada. |
| `featured`    | no | `true` para que aparezca en la portada. |

## Serie

Igual que una película, pero en lugar de `video` lleva `episodes`:

```json
{
  "title": "Mi serie",
  "episodes": [
    { "season": 1, "episode": 1, "title": "Piloto", "description": "…", "duration": "45 min", "video": "https://…/s1e1.mp4" }
  ]
}
```

Ver un ejemplo completo en [`repo-ejemplo.json`](repo-ejemplo.json).

> Agregá solamente contenido que tengas derecho a distribuir (tus propios videos, contenido con licencia o de dominio público).

## Listas M3U / M3U8

También se aceptan listas M3U (por URL, pegadas o subiendo el archivo en el panel):

```
#EXTM3U
#PLAYLIST:Nombre de la lista
#EXTINF:-1 tvg-logo="https://…/poster.jpg" group-title="Familia",Vacaciones (2023)
https://mi-servidor.com/videos/vacaciones.mp4
#EXTINF:-1 group-title="Cursos",Mi Curso S01E01 Introducción
https://mi-servidor.com/videos/curso-1.mp4
```

- Título: el texto después de la coma (o `tvg-name`). Un año entre paréntesis al final se toma como año.
- Póster: `tvg-logo`. Categoría (fila en la app): `group-title` o `#EXTGRP`.
- Series: los títulos con `S01E02`, `1x02` o `T1 E2` se agrupan en una serie con temporadas y episodios.

Ejemplo: [`lista-ejemplo.m3u`](lista-ejemplo.m3u).
