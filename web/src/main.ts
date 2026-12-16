import { createApp } from 'vue'
import { createPinia } from 'pinia'
import App from './App.vue'
import router from './router'
import './styles/tokens.css'
import './styles/element-theme.css'
import './styles/base.css'
import './styles/workspace.css'
// 命令式消息组件不在模板中渲染，按需插件无法感知，样式需全局引入
import 'element-plus/es/components/message/style/css'
import 'element-plus/es/components/message-box/style/css'

createApp(App)
  .use(createPinia())
  .use(router)
  .mount('#app')
