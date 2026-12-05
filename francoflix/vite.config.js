import react from '@vitejs/plugin-react'
import { defineConfig } from 'vite'

export default defineConfig({
  plugins: [react()],
  // En desarrollo, las llamadas a /api van al servidor de FrancoFlix (npm run dev:server).
  server: { proxy: { '/api': 'http://localhost:3001' } },
})
