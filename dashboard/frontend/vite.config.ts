import { svelte } from '@sveltejs/vite-plugin-svelte'
import { defineConfig } from 'vite'
import path from 'path'

export default defineConfig({
  plugins: [svelte()],
  build: {
    outDir: '../static',
    emptyOutDir: false,
    sourcemap: true,
    rollupOptions: {
      input: 'app.html',
      output: {
        entryFileNames: 'assets/[name]-[hash].js',
        chunkFileNames: 'assets/[name]-[hash].js',
        assetFileNames: 'assets/[name]-[hash].[ext]',
      },
    },
  },
  server: {
    port: 5173,
    allowedHosts: ['.e2b.app', '.agent37.app', '.on.boat.dev', 'localhost', '127.0.0.1'],
    proxy: {
      '/api': 'http://localhost:8000',
      '/ws': 'http://localhost:8000',
    },
  },
  resolve: {
    alias: {
      '$lib': path.resolve('./src/lib'),
    },
  },
})