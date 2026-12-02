import { defineConfig } from 'vite'
import vue from '@vitejs/plugin-vue'
/** 开发端口固定为 5173，同源 /api 代理到本机 Spring Boot 8081 端口。 */
export default defineConfig({ plugins: [vue()], server: { port: 5173, strictPort: true, proxy: {'/api': 'http://127.0.0.1:8081'} }, build: { chunkSizeWarningLimit: 850 } })
