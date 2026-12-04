import { createApp } from 'vue'
import 'ol/ol.css'
import './style.css'
import './screen.css'
import './map.css'
import './api.css'
import './operations.css'
import App from './App.vue'
/** 挂载水务大屏应用，共享地图和页面样式在启动时加载。 */
createApp(App).mount('#app')
