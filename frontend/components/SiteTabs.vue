<template>
  <view class="tabs-root" role="navigation" aria-label="主导航">
    <view class="tabs-inner">
      <shop-link v-for="item in items" :key="item.id" :url="item.url" open-type="reLaunch" class="tab" :class="{ selected: active === item.id }" :aria-current="active === item.id ? 'page' : undefined">
        <image :src="'/static/market/icons/' + item.icon + (active === item.id ? '-active' : '') + '.svg'" mode="aspectFit" />
        <text>{{ item.label }}</text>
      </shop-link>
    </view>
  </view>
</template>

<script>
// 主导航使用 reLaunch 切换顶层页面，active 对应这里的 id 和选中图标。
const items = [
  { id: 'home', label: '首页', icon: 'home', url: '/pages/index/index' },
  { id: 'category', label: '分类', icon: 'grid', url: '/pages/category/index' },
  { id: 'bag', label: '购物袋', icon: 'bag', url: '/pages/bag/index' },
  { id: 'account', label: '我的', icon: 'user', url: '/pages/account/index' }
]
export default { props: { active: String }, data() { return { items } } }
</script>

<style scoped>
.tabs-root { position: fixed; z-index: 20; left: 0; right: 0; bottom: 0; background: #fefdfd; border-top: 2px solid #393145; padding-bottom: env(safe-area-inset-bottom); }
.tabs-inner { max-width: 720px; height: 62px; margin: 0 auto; display: grid; grid-template-columns: repeat(4, 1fr); align-items: center; justify-items: center; }
.tab { display: flex; align-items: center; justify-content: center; gap: 9px; width: 115px; height: 38px; color: #62596e; font-size: 14px; line-height: 1.2; font-weight: 600; }
.tab image { width: 21px; height: 21px; image-rendering: pixelated; }
.tab.selected { color: #57328b; background: #eee6fd; border: 1px solid #c3addf; }
@media (max-width: 650px) {
  .tabs-inner { height: 57px; }
  .tab { justify-self: stretch; position: relative; width: auto; height: 100%; flex-direction: column; gap: 4px; font-size: 11px; line-height: 1; }
  .tab image { width: 19px; height: 19px; }
  .tab.selected { background: #f3edff; border: 0; }
  .tab.selected::before { content: ''; position: absolute; top: 0; width: 23px; height: 3px; background: #8b61c7; }
}
</style>
