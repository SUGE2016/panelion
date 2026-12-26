import { defineConfig } from 'vite'
import vue from '@vitejs/plugin-vue'
export default defineConfig({
  plugins: [vue()],
  base: '/identity-ui/',
  resolve: { alias: { '@': new URL('./src', import.meta.url).pathname } },
  css: {
    preprocessorOptions: {
      scss: {
        additionalData: '@use "@/shared/styles/element-plus/index.scss" as *;',
        silenceDeprecations: ['legacy-js-api'],
      },
    },
  },
  build: {
    rollupOptions: {
      output: {
        manualChunks: {
          vendor: ['element-plus', 'vue', 'vue-router', 'vue-i18n'],
        },
      },
    },
  },
})
