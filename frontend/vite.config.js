import { defineConfig } from 'vite'
import vue from '@vitejs/plugin-vue'
import { fileURLToPath, URL } from 'node:url'

export default defineConfig({
  plugins: [vue()],
  resolve: {
    alias: {
      '@': fileURLToPath(new URL('./src', import.meta.url))
    }
  },
  // Windows 沙箱下 esbuild 访问系统 %TEMP% 会被拒绝，改到项目内临时目录
  esbuild: {
    legalComments: 'none'
  },
  build: {
    outDir: 'dist',
    emptyOutDir: true
  },
  server: {
    port: 5178,
    strictPort: true,
    host: '127.0.0.1',
    // Windows 下工具写入会产生 .tmpdir 临时目录并触发 EBUSY，
    // 这里忽略所有临时目录，并关闭 usePolling 依赖的深度监听以避免 watcher 崩溃
    watch: {
      ignored: [
        '**/scripts/**',
        '**/screenshots/**',
        '**/.tmpdir/**',
        '**/*.tmpdir/**',
        '**/*.tmp',
        '**/node_modules/**',
        '**/dist/**',
        '**/.tmpbuild/**'
      ],
      usePolling: false,
      disableGlobbing: true
    },
    // 开发期代理：前端只用 VITE_API_BASE_URL，跨域问题在此层解决
    proxy: {
      '/api': {
        target: process.env.VITE_PROXY_TARGET || 'http://127.0.0.1:8080',
        changeOrigin: true
      }
    }
  }
})
