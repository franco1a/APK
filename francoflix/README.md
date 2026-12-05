# FrancoFlix

Aplicación de streaming hecha en **React + Vite**, inspirada en la experiencia de las grandes plataformas de video.

## Funciones
- Selector de perfiles ("¿Quién está viendo?"), con perfil **Niños** que sólo muestra contenido ATP.
- Portada con video de fondo que rota entre títulos destacados.
- Filas con desplazamiento horizontal: Top 10, Tendencias, Originales FrancoFlix, géneros…
- Ficha de detalle con títulos similares y botón **+ Mi lista** (se guarda por perfil).
- Reproductor a pantalla completa que recuerda en qué minuto te quedaste ("Seguir viendo").
- Secciones Series, Películas, Originales y Mi lista, y buscador por título o género.
- Diseño adaptable a celular, tablet y TV.

## Cómo correrla
```bash
cd francoflix
npm install
npm run dev      # desarrollo en http://localhost:5173
npm run build    # versión de producción en dist/
```

## Catálogo
El catálogo está en `src/data.js`. Para agregar un título, sumá un objeto con `title`, `description`,
`genres`, `colors` (degradado del póster) y `video` (URL de un .mp4 que tengas derecho a usar).

Los videos incluidos son películas abiertas de la Blender Foundation (Creative Commons) y clips de
muestra públicos; los "Originales FrancoFlix" son títulos ficticios de demostración.
