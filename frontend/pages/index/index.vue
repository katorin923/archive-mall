<template>
  <view class="shop-home">
    <SiteHeader />
    <view class="home-content sp-shell">
      <view class="hero">
        <view class="hero-scenery" />
        <view class="hero-copy">
          <view class="feature-label"><text class="pixel-star">✦</text><text>本期特辑</text><text class="issue">VOL. 01</text></view>
          <text class="hero-title">玩家补给站</text>
          <text class="hero-description">从复古掌机到原创周边，装满你的冒险背包。</text>
          <shop-link class="hero-button" url="/pages/category/index">
            <text>探索精选好物</text><image src="/static/market/icons/arrow.svg" mode="aspectFit" />
          </shop-link>
        </view>
      </view>

      <view class="departments" aria-label="商品分类">
        <shop-link v-for="item in categories" :key="item.id" :url="categoryUrl(item.id)" class="department" :style="{ backgroundColor: item.color }">
          <image class="department-sprite" :src="item.icon" mode="aspectFit" />
          <view class="department-type"><text class="department-name">{{ item.name }}</text><text class="department-en">{{ item.english }}</text></view>
          <image class="department-arrow" src="/static/market/icons/chevron.svg" mode="aspectFit" />
        </shop-link>
      </view>

      <navigator class="ranking-link" url="/pages/ranking/index">
        <text>✦ 品牌商品数排行榜</text><text>TOP 5　→</text>
      </navigator>

      <view class="featured">
        <view class="section-top">
          <view class="section-title"><image src="/static/market/icons/spark.svg" mode="aspectFit" /><text>热门补给</text></view>
          <shop-link class="section-all" url="/pages/category/index"><text>{{ catalogState === 'ready' ? '全部 ' + catalogTotal + ' 件商品' : '全部商品' }}</text><image src="/static/market/icons/arrow.svg" mode="aspectFit" /></shop-link>
        </view>
        <text v-if="catalogState === 'loading'" aria-live="polite">正在加载商品…</text>
        <button v-else-if="catalogState === 'error'" class="market-action" @click="searchCatalog()">重新加载商品</button>
        <view v-else class="product-grid">
          <MarketProduct v-for="item in catalogItems" :key="item.id" :product="item" />
        </view>
      </view>
    </view>
    <AgentChat />
    <SiteTabs active="home" />
  </view>
</template>

<script>
import SiteHeader from '@/components/SiteHeader.vue'
import SiteTabs from '@/components/SiteTabs.vue'
import AgentChat from '@/components/AgentChat.vue'
import MarketProduct from '@/components/MarketProduct.vue'
import { categories, categoryUrl } from '@/data/market.js'
import { useProductSearch } from '@/data/productSearch.js'

export default {
  components: { AgentChat, SiteHeader, SiteTabs, MarketProduct },
  // 首页的“热门补给”使用推荐顺序的第一页，展示 8 件商品，总数来自同一响应。
  setup() { return { categories, ...useProductSearch(8) } },
  // 从其他页面返回时重新读取首屏，避免继续显示过时的商品或总数。
  onShow() { this.searchCatalog() },
  methods: { categoryUrl }
}
</script>

<style scoped>
.shop-home { min-height: 100vh; background-color: #f8f7fc; background-image: radial-gradient(#d9d3e5 .75px, transparent .85px); background-size: 12px 12px; }
.home-content { padding-top: 21px; padding-bottom: calc(102px + env(safe-area-inset-bottom)); }
.hero { box-sizing: border-box; position: relative; isolation: isolate; overflow: hidden; height: clamp(276px, 21.4vw, 318px); border: 2px solid #302741; border-radius: 4px; box-shadow: 4px 4px 0 #c7bcd9; background: #231e54; }
.hero-scenery { position: absolute; z-index: -1; inset: 0; background: url('/static/market/icons/brand.svg') 82% 50% / auto 62% no-repeat, radial-gradient(#9571ce 1px, transparent 1px) 0 0 / 18px 18px, linear-gradient(110deg,#231e54 18%,#604394); }
.hero-copy { position: relative; height: 100%; box-sizing: border-box; padding: 28px clamp(30px, 4.3vw, 66px); display: flex; flex-direction: column; justify-content: center; align-items: flex-start; }
.feature-label { display: inline-flex; align-items: center; gap: 7px; color: #e4d6ff; font: 400 14px/1.15 SavePixel, sans-serif; }
.pixel-star { color: #d1f992; font: 24px/.7 SavePixel, sans-serif; }
.issue { padding-left: 9px; margin-left: 2px; border-left: 1px solid #877d9e; font: 700 10px/1.1 monospace; letter-spacing: .12em; }
.hero-title { display: block; margin: 15px 0 12px; color: #fff9df; font: 400 clamp(48px, 4.8vw, 74px)/1.08 SavePixel, sans-serif; letter-spacing: .015em; text-shadow: 4px 4px 0 #65518b, 7px 7px 0 #292044; }
.hero-description { color: #eee8fa; font-size: 15px; line-height: 1.65; letter-spacing: .025em; text-shadow: 1px 1px #252047; }
.hero-button { display: inline-flex; align-items: center; justify-content: center; gap: 17px; height: 45px; padding: 0 21px; margin-top: 25px; border: 2px solid #252039; border-radius: 2px; box-shadow: 3px 3px 0 #0f0d2d; background: #d3f791; color: #2e2c3c; font: 400 17px/1 SavePixel, sans-serif; }
.hero-button image { width: 16px; height: 16px; }
.departments { display: grid; grid-template-columns: repeat(4, minmax(0, 1fr)); gap: 16px; margin-top: 19px; }
.department { position: relative; min-width: 0; height: 76px; display: flex; align-items: center; gap: clamp(10px, 1.5vw, 22px); padding: 0 clamp(14px, 1.8vw, 28px); border: 1.5px solid #50445c; border-radius: 3px; box-shadow: 2px 2px 0 #cdc4d6; }
.department-sprite { width: 48px; height: 48px; flex: none; image-rendering: pixelated; }
.department-type { min-width: 0; display: flex; flex-direction: column; gap: 6px; }
.department-name { white-space: nowrap; font: 400 21px/1.1 SavePixel, sans-serif; }
.department-en { font: 500 11px/1 monospace; color: #62596c; }
.department-arrow { width: 12px; height: 12px; margin-left: auto; opacity: .7; flex: none; }
.ranking-link { display:flex; justify-content:space-between; align-items:center; margin-top:16px; padding:12px 16px; background:#302741; color:white; font:17px SavePixel, sans-serif; border-radius:4px; }
.ranking-link text:last-child { color:#d1f992; font-size:14px; }
.featured { margin-top: 26px; }
.section-top { display: flex; justify-content: space-between; align-items: center; gap: 12px; margin-bottom: 17px; }
.section-title { display: flex; align-items: center; gap: 12px; font: 400 30px/1.25 SavePixel, sans-serif; }
.section-title image { width: 23px; height: 23px; }
.section-all { display: inline-flex; align-items: center; gap: 10px; padding: 5px 0 5px 8px; font-size: 13px; color: #4d425e; font-weight: 600; }
.section-all image { width: 14px; height: 14px; }
.product-grid { display: grid; grid-template-columns: repeat(4, minmax(0, 1fr)); gap: 22px 18px; }
@media (hover:hover) { .department:hover, .hero-button:hover { transform: translate(-1px,-1px); box-shadow: 4px 4px 0 #a99cb8; } }
@media (max-width: 960px) {
  .home-content { padding-top: 19px; }
  .hero { height: 280px; }
  .hero-copy { padding: 24px 32px; }
  .hero-title { font-size: 53px; }
  .hero-description { font-size: 13px; }
  .departments { gap: 10px; }
  .department { padding: 0 12px; height: 71px; gap: 8px; }
  .department-sprite { width: 35px; height: 35px; }
  .department-name { font-size: 17px; }
  .department-en { font-size: 10px; }
  .department-arrow { width: 9px; height: 9px; }
  .product-grid { gap: 17px 12px; }
}
@media (max-width: 780px) {
  .product-grid { grid-template-columns: repeat(2, minmax(0, 1fr)); }
  .hero-scenery { background-position: 66% center; }
  .department-arrow { display: none; }
}
@media (max-width: 650px) {
  .home-content { padding-top: 15px; padding-bottom: calc(83px + env(safe-area-inset-bottom)); }
  .hero { height: 229px; box-shadow: 3px 3px 0 #c7bcd9; }
  .hero-scenery { background: linear-gradient(110deg,#231e54 18%,#604394); }
  .hero-copy { padding: 18px 21px; background: linear-gradient(90deg, rgba(33,26,77,.95) 0%, rgba(33,26,77,.88) 29%, rgba(33,26,77,.19) 73%, transparent); }
  .feature-label { font-size: 12px; gap: 5px; }
  .pixel-star { font-size: 18px; }
  .issue { font-size: 9px; padding-left: 6px; }
  .hero-title { font-size: 39px; margin: 12px 0 10px; text-shadow: 3px 3px 0 #65518b, 5px 5px 0 #292044; }
  .hero-description { max-width: 190px; font-size: 12px; line-height: 1.7; color: #f4ecfc; }
  .hero-button { height: 36px; gap: 10px; padding: 0 13px; margin-top: 16px; font-size: 14px; }
  .hero-button image { width: 13px; height: 13px; }
  .departments { grid-template-columns: repeat(2, minmax(0, 1fr)); margin-top: 15px; gap: 9px 11px; }
  .department { height: 58px; gap: 10px; padding: 0 12px; }
  .department-sprite { width: 35px; height: 35px; }
  .department-type { gap: 4px; }
  .department-name { font-size: 17px; }
  .department-arrow { display: block; width: 9px; height: 9px; }
  .featured { margin-top: 22px; }
  .section-top { margin-bottom: 12px; }
  .section-title { font-size: 24px; gap: 9px; }
  .section-title image { width: 19px; height: 19px; }
  .section-all { font-size: 12px; gap: 6px; }
  .section-all image { width: 12px; height: 12px; }
  .product-grid { gap: 15px 11px; }
}
@media (max-width: 365px) {
  .department { padding: 0 8px; gap: 6px; }
  .department-sprite { width: 31px; height: 31px; }
  .hero-copy { padding-left: 14px; }
}
</style>
