import { defineConfig, loadEnv } from 'vite'
import vue from '@vitejs/plugin-vue'
import { fileURLToPath, URL } from 'node:url'

export default defineConfig(({ mode }) => {
  /**
   * 后端地址不写死。8080 常被本机其他项目占着，一旦撞端口就得改代码，
   * 而改代码又容易顺手提交上去。这里允许用 API_TARGET 覆盖：
   *   API_TARGET=http://127.0.0.1:8081 npm run dev
   * 不设时仍是 8080，与 .env.example 和 README 的描述一致。
   */
  const env = loadEnv(mode, '.', '')
  const apiTarget = env.API_TARGET || 'http://127.0.0.1:8080'

  return {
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
          target: apiTarget,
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
  }
})
