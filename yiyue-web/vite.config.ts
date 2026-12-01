import { defineConfig } from 'vite'
import { env } from 'node:process'
import vue from '@vitejs/plugin-vue'
export default defineConfig({
  plugins: [vue()],
  preview: {
    proxy: { '/api': { target: env.API_PROXY_TARGET || 'http://127.0.0.1:8080' } },
  },
  server: {
    port: 5173,
    proxy: { '/api': { target: env.API_PROXY_TARGET || 'http://127.0.0.1:8080' } },
  },
})
