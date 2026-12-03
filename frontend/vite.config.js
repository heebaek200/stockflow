import { defineConfig } from 'vite'
import react from '@vitejs/plugin-react'
import tailwindcss from '@tailwindcss/vite'
import basicSsl from '@vitejs/plugin-basic-ssl'

export default defineConfig(async ({ command, mode }) => {
  const plugins = [react(), tailwindcss()]
  const usingMocks = command === 'serve' && mode === 'mock'

  if (command === 'serve') plugins.push(basicSsl())
  if (usingMocks) {
    const { mockApiPlugin } = await import('./mocks/mockApiPlugin.js')
    plugins.push(mockApiPlugin())
  }

  return {
    plugins,
    server: {
      host: 'localhost',
      port: 5173,
      strictPort: true,
      proxy: usingMocks ? undefined : { '/api': 'http://127.0.0.1:8080' },
    },
  }
})
