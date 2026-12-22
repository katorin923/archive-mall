<template>
  <view class="market-page">
    <SiteHeader />
    <view class="market-shell sp-shell">
      <view class="crumbs">
        <shop-link url="/pages/index/index" open-type="reLaunch">首页</shop-link><text class="crumb-separator">/</text>
        <shop-link :url="categoryLink">{{ categoryName }}</shop-link><text class="crumb-separator">/</text>
        <text class="crumb-current">商品详情</text>
      </view>

      <template v-if="product">
        <view class="product-layout">
          <view class="photo-frame">
            <image class="product-photo" :src="productImageUrl(product.image)" mode="aspectFill" :alt="product.name" />
            <text v-if="product.tag" class="photo-tag">{{ product.tag }}</text>
          </view>
          <view class="product-summary">
            <shop-link class="category-link" :url="categoryLink">{{ categoryName }}<text class="chevron"></text></shop-link>
            <text class="product-title">{{ product.name }}</text>
            <text class="description">{{ product.description }}</text>
            <view class="price-row">
              <text class="currency">¥</text><text class="price">{{ product.price }}</text>
            </view>
            <view class="attributes">
              <view v-if="product.brand" class="attribute"><text>品牌 / 工作室</text><text>{{ product.brand }}</text></view>
              <view class="attribute"><text>规格</text><text>{{ product.spec }}</text></view>
            </view>
            <view class="actions">
              <button class="market-action purchase" @click="addToBag">加入购物袋</button>
              <FavoriteButton :key="id" :product-id="id" :product-name="product.name" />
            </view>
            <shop-link class="bag-link" url="/pages/bag/index">查看购物袋<text class="chevron"></text></shop-link>
          </view>
        </view>
        <view v-if="product.details && product.details.length" class="product-details">
          <view class="section-head"><text class="section-name">图文详情</text></view>
          <view class="detail-sheet">
            <view v-for="(section, index) in product.details" :key="index" class="detail-section">
              <text v-if="section.title" class="detail-title">{{ section.title }}</text>
              <text v-if="section.text" class="detail-text">{{ section.text }}</text>
              <image v-if="section.image" class="detail-image" :src="productImageUrl(section.image)" :alt="section.alt || product.name" mode="widthFix" lazy-load />
            </view>
          </view>
        </view>
        <view v-if="picks.length" class="recommendations">
          <view class="section-head">
            <text class="section-name">你可能也喜欢</text>
            <shop-link class="more-link" :url="categoryLink">逛逛同类<text class="chevron"></text></shop-link>
          </view>
          <view class="recommendation-grid"><MarketProduct v-for="item in picks" :key="item.id" :product="item" /></view>
        </view>
      </template>
      <view v-else-if="loadState === 'loading'" class="unknown-product" aria-live="polite">
        <text class="section-name">正在加载商品…</text>
      </view>
      <view v-else-if="loadState === 'error'" class="unknown-product" aria-live="polite">
        <text class="section-name">商品详情加载失败</text>
        <button class="market-action" @click="loadProduct">重新加载</button>
      </view>
      <view v-else class="unknown-product">
        <text class="section-name">商品已下架或不存在</text>
        <shop-link class="market-action" url="/pages/category/index">浏览全部商品</shop-link>
      </view>
    </view>
    <SiteTabs active="category" />
  </view>
</template>

<script>
import SiteHeader from '@/components/SiteHeader.vue'
import SiteTabs from '@/components/SiteTabs.vue'
import MarketProduct from '@/components/MarketProduct.vue'
import { baseUrl, productImageUrl } from '@/data/api.js'
import FavoriteButton from '@/components/FavoriteButton.vue'
import { products, categories, categoryUrl, loadProducts } from '@/data/market.js'
import { shoppingAction } from '@/data/shopping.js'

export default {
  components: { SiteHeader, SiteTabs, MarketProduct, FavoriteButton },
  data() { return { id: '', product: null, loadState: 'loading', requestVersion: 0 } },
  computed: {
    // 接口提供分类代码，面包屑使用分类表中的中文名。
    categoryName() {
      const match = this.product && categories.find(item => item.id === this.product.category)
      return match ? match.name : '商品分类'
    },
    categoryLink() { return this.product ? categoryUrl(this.product.category) : '/pages/category/index' },
    // 从目录中排除当前商品，优先展示同分类，再用其他分类补足最多四件。
    picks() {
      if (!this.product) return []
      const others = products.value.filter(item => item.id !== this.id)
      return [
        ...others.filter(item => item.category === this.product.category),
        ...others.filter(item => item.category !== this.product.category)
      ].slice(0, 4)
    }
  },
  /**
   * 统一商品 ID 的大小写后再请求详情，便于与响应中的十六进制主键比较。
   * @param {object} [options] 路由参数，id 为详情页对应的商品 ID
   */
  onLoad(options = {}) {
    this.id = String(options.id || '').toLowerCase()
  },
  onShow() { this.loadProduct() },
  methods: {
    productImageUrl,
    // 格式无效和 404 对应“找不到商品”，其他请求失败保留重试入口。
    loadProduct() {
      const version = ++this.requestVersion
      if (!/^[0-9a-f]{24}$/.test(this.id)) {
        this.loadState = 'missing'
        return
      }
      this.product = null
      this.loadState = 'loading'
      uni.request({
        url: baseUrl + '/api/products/' + encodeURIComponent(this.id),
        timeout: 10000,
        success: ({ statusCode, data }) => {
          if (version !== this.requestVersion) return
          if (statusCode === 200 && data && data._id === this.id) {
            this.product = data
            this.loadState = 'ready'
            loadProducts()
          } else {
            this.loadState = statusCode === 404 ? 'missing' : 'error'
          }
        },
        fail: () => { if (version === this.requestVersion) this.loadState = 'error' }
      })
    },
    // 每次成功请求增加一件，登录被取消时停留在详情页。
    async addToBag() {
      try {
        const added = await shoppingAction('/api/bag/' + encodeURIComponent(this.id), 'POST')
        if (added) uni.showToast({ title: '已加入购物袋', icon: 'none' })
      } catch {
        uni.showToast({ title: '加袋未确认，请查看购物袋', icon: 'none' })
      }
    }
  }
}
</script>

<style scoped>
@import '../../styles/market-interior.css';
.product-layout { display: grid; grid-template-columns: minmax(0, 1.05fr) minmax(0, 1fr); align-items: center; gap: clamp(28px, 5vw, 68px); }
.photo-frame { position: relative; aspect-ratio: 1.24; border: 2px solid #29263d; overflow: hidden; border-radius: 4px; box-shadow: 5px 5px 0 #29263d; background: #ece5f5; }
.product-photo { width: 100%; height: 100%; display: block; }
.photo-tag { position: absolute; left: 17px; top: 16px; padding: 4px 9px; border: 2px solid #29263d; border-radius: 2px; box-shadow: 2px 2px 0 #29263d; color: #29263d; background: #d8f78d; font-size: 12px; font-weight: 700; }
.product-summary { max-width: 500px; padding: 12px 0; }
.category-link, .bag-link { display: inline-flex; align-items: center; gap: 8px; color: #6441a6; font-size: 13px; font-weight: 600; }
.product-title { display: block; margin: 13px 0; color: #29263d; font-family: 'SavePixel', 'PingFang SC', sans-serif; font-size: clamp(30px, 3vw, 44px); font-weight: 750; letter-spacing: .01em; line-height: 1.25; }
.description { display: block; color: #675f73; font-size: 15px; line-height: 1.8; }
.price-row { display: flex; align-items: baseline; flex-wrap: wrap; margin: 22px 0; color: #5931b1; }
.currency { padding-right: 4px; font-family: 'Courier New', monospace; font-weight: 700; font-size: 21px; }
.price { font-family: 'Courier New', monospace; font-size: 39px; font-weight: 750; line-height: 1; letter-spacing: -.06em; }
.attributes { display: grid; gap: 13px; padding: 18px 0; border-top: 1px solid #cfc7db; border-bottom: 1px solid #cfc7db; }
.attribute { display: flex; align-items: baseline; gap: 16px; font-size: 14px; }
.attribute text:first-child { min-width: 90px; flex-shrink: 0; color: #71677d; }
.actions { display: flex; align-items: stretch; gap: 12px; margin-top: 20px; }
.purchase { width: 60%; min-height: 46px; }
.bag-link { margin-top: 15px; font-weight: 500; }
.product-details { margin-top: clamp(36px, 5vw, 64px); }
.detail-sheet { padding: clamp(20px, 4vw, 48px); background: #fff; border: 2px solid #373044; border-radius: 4px; box-shadow: 3px 3px 0 #d6cfe0; }
.detail-section { max-width: 850px; margin: 0 auto; }
.detail-section + .detail-section { margin-top: 28px; padding-top: 24px; border-top: 1px solid #ded8e8; }
.detail-title { display: block; color: #3f3350; font-size: clamp(18px, 2vw, 23px); font-weight: 650; line-height: 1.45; }
.detail-text { display: block; margin-top: 8px; color: #625b70; font-size: 15px; line-height: 1.9; white-space: pre-line; }
.detail-image { display: block; width: 100%; height: auto; margin-top: 18px; border-radius: 3px; }
.unknown-product { display: flex; min-height: 260px; flex-direction: column; align-items: center; justify-content: center; gap: 20px; background: #eee7fa; border: 2px dashed #ad9bc0; border-radius: 4px; }
@media (max-width: 720px) {
  .product-layout { grid-template-columns: minmax(0, 1fr); gap: 23px; }
  .photo-frame { max-height: 420px; aspect-ratio: 1.18; box-shadow: 3px 3px 0 #29263d; }
  .photo-tag { top: 11px; left: 11px; }
  .product-summary { max-width: none; padding: 0; }
  .product-title { margin: 9px 0; font-size: 30px; }
  .description { font-size: 14px; }
  .price-row { margin: 16px 0; }
  .price { font-size: 32px; }
  .attributes { gap: 9px; padding: 13px 0; }
  .actions { margin-top: 16px; }
  .purchase { width: auto; flex: 1; }
}
</style>
