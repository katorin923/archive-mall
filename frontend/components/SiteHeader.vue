<template>
  <view class="site-header">
    <view class="header-inner sp-shell">
      <shop-link class="brand" url="/pages/index/index" open-type="reLaunch" aria-label="存档商店首页">
        <image class="brand-mark" src="/static/market/icons/brand.svg" mode="aspectFit" />
        <view class="brand-type"><text class="brand-cn">存档商店</text><text class="brand-en">SAVE POINT</text></view>
      </shop-link>
      <view class="desktop-nav">
        <shop-link url="/pages/index/index" open-type="reLaunch" class="nav-item" :class="{ current: route === 'index' }">商店首页</shop-link>
        <shop-link url="/pages/category/index" open-type="reLaunch" class="nav-item" :class="{ current: route === 'category' }">全部分类</shop-link>
      </view>
      <view class="search-bar">
        <button class="search-submit" aria-label="搜索商品" @click="search"><image src="/static/market/icons/search.svg" mode="aspectFit" /></button>
        <input v-model="query" class="search-input" placeholder="搜索游戏、装备和周边" placeholder-class="search-placeholder" confirm-type="search" aria-label="搜索游戏、装备和周边" @confirm="search" />
      </view>
      <view class="header-tools">
        <shop-link class="tool" url="/pages/category/index?saved=1" aria-label="我的收藏"><image src="/static/market/icons/heart.svg" mode="aspectFit" /></shop-link>
        <shop-link class="tool" url="/pages/bag/index" open-type="reLaunch" aria-label="购物袋"><image src="/static/market/icons/bag.svg" mode="aspectFit" /></shop-link>
      </view>
    </view>
  </view>
</template>

<script>
export default {
  data() { return { query: '', route: '' } },
  // 从当前页面路由恢复导航高亮和搜索词，直接打开搜索结果页也能回显。
  mounted() {
    const pages = getCurrentPages()
    const current = pages[pages.length - 1]
    this.route = current && current.route ? current.route.split('/')[1] : ''
    this.query = current && current.options && current.options.q || ''
  },
  methods: {
    // 在分类页内重复搜索时替换当前页，从其他页面发起搜索则保留返回路径。
    search() {
      const value = this.query.trim()
      const url = '/pages/category/index' + (value ? '?q=' + encodeURIComponent(value) : '')
      if (this.route === 'category') uni.redirectTo({ url })
      else uni.navigateTo({ url })
    }
  }
}
</script>

<style scoped>
.site-header { position: relative; z-index: 3; background: #fff; border-bottom: 2px solid #302a40; padding-top: var(--status-bar-height, 0px); }
.header-inner { height: 70px; display: flex; align-items: center; gap: 35px; }
.brand { flex: none; display: flex; gap: 12px; align-items: center; }
.brand-mark { width: 43px; height: 43px; image-rendering: pixelated; }
.brand-type { display: flex; flex-direction: column; gap: 4px; }
.brand-cn { font: 400 26px/.96 SavePixel, sans-serif; letter-spacing: .03em; color: #29233b; white-space: nowrap; }
.brand-en { font: 700 10px/1 monospace; letter-spacing: .19em; color: #68489a; }
.desktop-nav { align-self: stretch; display: flex; align-items: stretch; margin-left: 12px; gap: 27px; }
.nav-item { position: relative; display: flex; align-items: center; font-size: 14px; font-weight: 600; white-space: nowrap; color: #645d70; }
.nav-item.current { color: #6338b1; }
.nav-item.current::after { position: absolute; bottom: 14px; left: 1px; right: 1px; height: 3px; content: ''; background: #a388de; }
.search-bar { display: flex; width: min(28vw, 320px); height: 39px; margin-left: auto; align-items: center; background: #f7f5fb; border: 1.5px solid #aba4bc; border-radius: 3px; }
.search-bar:focus-within { border-color: #6d45b9; }
.search-submit { display: flex; flex: none; align-items: center; justify-content: center; width: 38px; height: 100%; padding: 0; background: transparent; }
.search-submit image { width: 17px; height: 17px; }
.search-input { flex: 1; min-width: 0; height: 100%; margin-right: 10px; font-size: 13px; color: #352d48; }
.search-placeholder { color: #81798e; }
.header-tools { display: flex; align-items: center; gap: 11px; margin-left: -16px; }
.tool { display: flex; align-items: center; justify-content: center; height: 39px; width: 39px; border: 1.5px solid #c9c2d3; border-radius: 3px; background: #fff; }
.tool image { width: 20px; height: 20px; }
@media (hover:hover) { .tool:hover { background: #eee8fc; border-color: #665081; } .nav-item:hover { color: #6538b4; } }
@media (max-width: 960px) {
  .header-inner { gap: 22px; height: 69px; }
  .desktop-nav { margin-left: 0; gap: 18px; }
  .header-tools { margin-left: -8px; gap: 7px; }
}
@media (max-width: 720px) {
  .desktop-nav { display: none; }
  .search-bar { width: auto; flex: 1; }
}
@media (max-width: 540px) {
  .header-inner { height: auto; min-height: 102px; display: grid; grid-template-columns: 1fr auto; column-gap: 10px; row-gap: 8px; padding: 10px 0; }
  .brand { gap: 8px; justify-self: start; }
  .brand-mark { width: 32px; height: 32px; }
  .brand-cn { font-size: 21px; }
  .brand-en { font-size: 8px; letter-spacing: .16em; }
  .brand-type { gap: 3px; }
  .header-tools { margin-left: 0; grid-column: 2; grid-row: 1; gap: 7px; }
  .tool { height: 33px; width: 33px; }
  .tool image { width: 17px; height: 17px; }
  .search-bar { grid-row: 2; grid-column: 1/-1; width: 100%; height: 33px; margin: 0; }
  .search-submit { width: 32px; }
  .search-submit image { width: 15px; height: 15px; }
  .search-input { font-size: 12px; }
}
</style>
