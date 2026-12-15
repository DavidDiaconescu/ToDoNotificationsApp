import { federation } from '@module-federation/vite'
import react from '@vitejs/plugin-react'
import { defineConfig } from 'vite'

// Host (shell). Remote entry URLs are resolved at build time; defaults target the local dev/preview servers.
const tasksEntry = process.env.TASKS_MFE_ENTRY ?? 'http://localhost:5174/remoteEntry.js'
const notificationsEntry = process.env.NOTIFICATIONS_MFE_ENTRY ?? 'http://localhost:5175/remoteEntry.js'

// Dev proxy targets. Locally run services: gateway :8080, notification-service :8082.
// Against the full Docker system use API_TARGET=http://localhost WS_TARGET=http://localhost
const apiTarget = process.env.API_TARGET ?? 'http://localhost:8080'
const wsTarget = process.env.WS_TARGET ?? 'http://localhost:8082'

export default defineConfig({
  devtools: {
    apply: 'serve',
  },
  plugins: [
    react(),
    federation({
      name: 'shell',
      remotes: {
        tasks_mfe: {
          type: 'module',
          name: 'tasks_mfe',
          entry: tasksEntry,
          entryGlobalName: 'tasks_mfe',
          shareScope: 'default',
        },
        notifications_mfe: {
          type: 'module',
          name: 'notifications_mfe',
          entry: notificationsEntry,
          entryGlobalName: 'notifications_mfe',
          shareScope: 'default',
        },
      },
      filename: 'remoteEntry.js',
      shared: {
        react: { singleton: true },
        'react-dom': { singleton: true },
      },
      dts: false,
    }),
  ],
  server: {
    port: 5173,
    strictPort: true,
    proxy: {
      '/api': { target: apiTarget, changeOrigin: true },
      '/ws': { target: wsTarget, ws: true, changeOrigin: true },
    },
  },
  preview: { port: 5173, strictPort: true },
  build: { target: 'esnext' },
})
