import { federation } from '@module-federation/vite'
import react from '@vitejs/plugin-react'
import { defineConfig } from 'vite'

// Remote micro-frontend. MFE_BASE lets Docker serve it behind nginx under a sub-path (e.g. /mfe/notifications/).
const base = process.env.MFE_BASE ?? '/'

export default defineConfig({
  base,
  devtools: {
    apply: 'serve',
  },
  plugins: [
    react(),
    federation({
      name: 'notifications_mfe',
      filename: 'remoteEntry.js',
      exposes: {
        './NotificationsApp': './src/NotificationsApp.tsx',
      },
      shared: {
        react: { singleton: true },
        'react-dom': { singleton: true },
      },
      dts: false,
    }),
  ],
  server: { port: 5175, strictPort: true, origin: 'http://localhost:5175' },
  preview: { port: 5175, strictPort: true },
  build: { target: 'esnext' },
})
