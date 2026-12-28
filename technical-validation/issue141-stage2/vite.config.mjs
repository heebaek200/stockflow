import { defineConfig } from 'vite'
import react from '@vitejs/plugin-react'
import tailwindcss from '@tailwindcss/vite'
import { fileURLToPath } from 'node:url'
import { mockApi } from './mock-api.mjs'
export default defineConfig({
  publicDir: fileURLToPath(new URL('../../frontend/public', import.meta.url)),
  plugins: [react(), tailwindcss(), mockApi()],
  resolve: { dedupe: ['react', 'react-dom'], alias: {
    react: fileURLToPath(new URL('./node_modules/react', import.meta.url)),
    'react-dom': fileURLToPath(new URL('./node_modules/react-dom', import.meta.url)),
  } },
  server: { host: '127.0.0.1', port: 18142, strictPort: true,
    fs: { allow: [fileURLToPath(new URL('../..', import.meta.url))] } },
  build: { outDir: 'dist' },
})
