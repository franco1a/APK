import react from '@vitejs/plugin-react'
import { defineConfig } from 'vite'

export default defineConfig({
  plugins: [react()],
  // Rutas relativas: la misma web sirve desde el servidor y dentro del APK.
  base: './',
  build: {
    // Compatible con WebViews de televisores y Fire TV más viejos.
    target: ['es2019', 'chrome79'],
    cssTarget: 'chrome79',
  },
  // En desarrollo, las llamadas a /api van al servidor de FrancoFlix (npm run dev:server).
  server: { proxy: { '/api': 'http://localhost:3001' } },
})
