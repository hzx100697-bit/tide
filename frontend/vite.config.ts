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
  server: {
    port: 5173,
    proxy: {
      // 开发期用代理避免跨域；生产由 Nginx 转发 /api
      '/api': {
        target: 'http://127.0.0.1:8080',
        changeOrigin: true
      }
    }
  },
  build: {
    rollupOptions: {
      output: {
        /**
         * Element Plus 体积约 1MB，单独分包让首屏只加载自己用到的页面代码。
         *
         * 注意：这里不要预先声明 echarts —— 若声明了但当前没有任何页面 import，
         * Rollup 会产出一个 0 字节的 chunk，看着像「已分包」实际是空文件。
         * 等趋势图页面真正引入 echarts 时再把它加回来。
         */
        manualChunks: {
          element: ['element-plus']
        }
      }
    }
  }
})
