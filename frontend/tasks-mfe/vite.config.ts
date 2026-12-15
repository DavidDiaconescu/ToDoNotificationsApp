import { federation } from '@module-federation/vite'
import react from '@vitejs/plugin-react'
import { defineConfig } from 'vite'

// Remote micro-frontend. MFE_BASE lets Docker serve it behind nginx under a sub-path (e.g. /mfe/tasks/).
const base = process.env.MFE_BASE ?? '/'

export default defineConfig({
  base,
  devtools: {
    apply: 'serve',
  },
  plugins: [
    react(),
    federation({
      name: 'tasks_mfe',
      filename: 'remoteEntry.js',
      exposes: {
        './TasksApp': './src/TasksApp.tsx',
      },
      shared: {
        react: { singleton: true },
        'react-dom': { singleton: true },
      },
      dts: false,
    }),
  ],
  server: { port: 5174, strictPort: true, origin: 'http://localhost:5174' },
  preview: { port: 5174, strictPort: true },
  build: { target: 'esnext' },
})
