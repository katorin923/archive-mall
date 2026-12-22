import App from './App'

// #ifndef VUE3
// Vue 2 入口挂载根实例，并引入 uni-app 旧版异步 API 的适配器。
import Vue from 'vue'
import './uni.promisify.adaptor'
Vue.config.productionTip = false
App.mpType = 'app'
const app = new Vue({
	...App
})
app.$mount()
// #endif

// #ifdef VUE3
import {
	createSSRApp
} from 'vue'
/** Vue 3 入口按 uni-app 约定返回应用实例，由平台完成挂载。 */
export function createApp() {
	const app = createSSRApp(App)
	return {
		app
	}
}
// #endif
