/// <reference types="vite/client" />

declare const __SHYID_MOCK__: boolean

declare module '*.vue' {
  import type { DefineComponent } from 'vue'
  const component: DefineComponent<object, object, unknown>
  export default component
}
