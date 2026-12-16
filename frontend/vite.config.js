import { defineConfig, loadEnv } from 'vite'
import vue from '@vitejs/plugin-vue'

export default defineConfig(({ mode }) => ({
  plugins: [vue(), {
    name: 'expiry-android-api',
    generateBundle() {
      const base = (loadEnv(mode, process.cwd()).VITE_API_BASE_URL || 'http://localhost:8080').replace(/\/$/, '')
      this.emitFile({ type: 'asset', fileName: 'android-api.json', source: JSON.stringify({ base }) })
    },
  }],
  server: { host: '0.0.0.0', port: 5173 },
}))
