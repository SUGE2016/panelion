/// <reference types="vite/client" />

declare module '*.vue' {
  import type { DefineComponent } from 'vue'
  const component: DefineComponent<Record<string, unknown>, Record<string, unknown>, unknown>
  export default component
}

declare module 'element-plus/dist/locale/zh-cn.mjs' {
  const locale: typeof import('element-plus/es/locale/lang/zh-cn').default
  export default locale
}

declare module 'element-plus/dist/locale/en.mjs' {
  const locale: typeof import('element-plus/es/locale/lang/zh-cn').default
  export default locale
}

declare module 'qs'

interface ImportMetaEnv {
  readonly VITE_APP_TITLE: string
  readonly VITE_API_BASE_URL: string
}

interface ImportMeta {
  readonly env: ImportMetaEnv
}

export interface GlobalConfig {
  [key: string]: unknown
  apiUrl?: string
  kanbanApiUrl?: string
  auth?: string
  ssoAuthorize?: string
  baseSize?: number
  regionData?: Record<string, unknown>
}

declare module '@vue/runtime-core' {
  interface ComponentCustomProperties {
    $config: GlobalConfig
  }
}

declare global {
  interface Window {
    __APP_CONFIG__?: GlobalConfig
  }
}
