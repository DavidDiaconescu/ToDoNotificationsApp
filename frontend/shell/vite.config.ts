import { federation } from '@module-federation/vite'
import react from '@vitejs/plugin-react'
import { defineConfig } from 'vite'

// Host (shell). Remote entry URLs are resolved at build time; defaults target the local dev/preview servers.
const tasksEntry = process.env.TASKS_MFE_ENTRY ?? 'http://localhost:5174/remoteEntry.js'
const notificationsEntry = process.env.NOTIFICATIONS_MFE_ENTRY ?? 'http://localhost:5175/remoteEntry.js'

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
  server: { port: 5173, strictPort: true },
  preview: { port: 5173, strictPort: true },
  build: { target: 'esnext' },
})
