<template>
  <!-- #ifdef H5 -->
  <a class="shop-link" :href="$router.resolve(url).href" @click="follow"><slot /></a>
  <!-- #endif -->
  <!-- #ifndef H5 -->
  <navigator :url="url" :open-type="openType"><slot /></navigator>
  <!-- #endif -->
</template>

<script>
// H5 渲染带真实 href 的链接，其他平台将打开方式传给 uni-app 的 navigator。
export default {
  props: {
    url: { type: String, required: true },
    openType: { type: String, default: 'navigate' }
  },
  // #ifdef H5
  methods: {
    /**
     * 将普通左键点击交给 uni-app 的页面栈，修饰键点击仍按浏览器习惯打开链接。
     * @param {MouseEvent} event 浏览器链接的点击事件
     */
    follow(event) {
      if (event.defaultPrevented || event.button !== 0 || event.metaKey || event.ctrlKey || event.shiftKey || event.altKey) return
      event.preventDefault()
      const pages = getCurrentPages()
      const current = pages[pages.length - 1]
      if (current && current.$page.fullPath === this.url) return
      uni.navigateTo({ url: this.url })
    }
  }
  // #endif
}
</script>
