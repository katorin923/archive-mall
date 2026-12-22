<template>
  <view class="market-page">
    <SiteHeader />
    <view class="market-shell sp-shell">
      <view class="crumbs">
        <shop-link url="/pages/index/index" open-type="reLaunch">首页</shop-link>
        <text class="crumb-separator">/</text><text class="crumb-current">{{ title }}</text>
      </view>
      <view class="page-heading"><text class="page-title">{{ title }}</text></view>
      <view class="catalog-layout">
        <view class="category-panel">
          <text class="filter-heading">按品类浏览</text>
          <view class="category-list">
            <button
              v-for="item in filters" :key="item.id"
              class="plain-control category-option" :class="{ selected: selected === item.id }"
              :aria-pressed="selected === item.id" @click="selectCategory(item.id)"
            >
              <view class="category-art" :style="{ backgroundColor: item.color }">
                <image :src="item.icon" mode="aspectFit" />
              </view>
              <text>{{ item.name }}</text>
            </button>
          </view>
        </view>
        <view class="results">
          <view v-if="(savedOnly ? listState : catalogState) === 'ready'" class="result-head">
            <view>
              <text class="section-name">{{ currentFilter.name }}</text>
              <text class="result-count">共 {{ resultCount }} 件商品</text>
            </view>
            <picker v-if="resultCount > 1" mode="selector" :range="sortOptions" range-key="name" :value="sortIndex" @change="selectSort">
              <view class="sort-option">
                <text>{{ sortOptions[sortIndex].name }}</text>
                <image src="/static/market/icons/down.svg" mode="aspectFit" />
              </view>
            </picker>
          </view>
          <MemberListStatus v-if="savedOnly && listState !== 'ready'" :state="listState" name="我的收藏" next="saved" @retry="loadItems" />
          <view v-else-if="!savedOnly && catalogState !== 'ready'" class="no-results" aria-live="polite">
            <text>{{ catalogState === 'loading' ? '正在加载商品…' : '商品列表加载失败' }}</text>
            <button v-if="catalogState === 'error'" class="market-action" @click="refreshResults">重新加载</button>
          </view>
          <view v-else-if="visibleProducts.length" class="catalog-grid">
            <MarketProduct v-for="item in visibleProducts" :key="item.id" :product="item" :saved="savedOnly" @removed="removeItem" />
            <button v-if="savedOnly ? savedLimit < resultCount : moreState !== 'done'" class="market-action load-more" :disabled="moreState === 'loading'" @click="showMore">{{ moreLabel }}</button>
          </view>
          <view v-else class="no-results">
            <image :src="savedOnly ? '/static/market/icons/heart.svg' : '/static/market/icons/search.svg'" mode="aspectFit" />
            <text class="empty-heading">{{ emptyHeading }}</text>
            <text class="page-caption">{{ emptyHint }}</text>
            <shop-link v-if="savedOnly || query" url="/pages/category/index" class="market-action">浏览全部商品</shop-link>
            <button v-else class="market-action" @click="selectCategory('')">浏览全部商品</button>
          </view>
        </view>
      </view>
    </view>
    <SiteTabs active="category" />
  </view>
</template>

<script>
import SiteHeader from '@/components/SiteHeader.vue'
import SiteTabs from '@/components/SiteTabs.vue'
import MarketProduct from '@/components/MarketProduct.vue'
import MemberListStatus from '@/components/MemberListStatus.vue'
import { categories } from '@/data/market.js'
import { useProductSearch } from '@/data/productSearch.js'
import { useShoppingList } from '@/data/shopping.js'

const allCategory = { id: '', name: '全部商品', icon: '/static/market/icons/grid.svg', color: '#dfd4ff' }
const pageSize = 24

export default {
  components: { SiteHeader, SiteTabs, MarketProduct, MemberListStatus },
  // 分类页和收藏页共用展示组件，各自维护加载状态和商品来源。
  setup() { return { ...useShoppingList('/api/favorites'), ...useProductSearch(pageSize) } },
  data() {
    return {
      filters: [allCategory, ...categories], selected: '', query: '', savedOnly: false, savedLimit: pageSize,
      sortIndex: 0,
      sortOptions: [
        { id: 'RECOMMENDED', name: '推荐排序' },
        { id: 'PRICE_ASC', name: '价格从低到高' },
        { id: 'PRICE_DESC', name: '价格从高到低' }
      ]
    }
  },
  computed: {
    currentFilter() {
      return this.filters.find(item => item.id === this.selected) || allCategory
    },
    title() {
      if (this.savedOnly) return '我的收藏'
      return this.query ? '搜索「' + this.query + '」' : '商品分类'
    },
    // 收藏一次取回后在本地筛选。推荐顺序沿用收藏列表，价格排序作用于筛选后的副本。
    filteredFavorites() {
      const query = this.query.toLowerCase()
      const items = this.items.filter(item => {
        if (this.selected && item.category !== this.selected) return false
        if (!query) return true
        const category = categories.find(entry => entry.id === item.category)
        return [item.name, item.brand, item.tag, item.spec, item.description, category && category.name].join(' ').toLowerCase().includes(query)
      })
      if (!this.sortIndex) return items
      const direction = this.sortIndex === 1 ? 1 : -1
      return items.sort((left, right) => (left.price - right.price) * direction)
    },
    // 收藏通过展示条数分批展开，目录则直接使用服务端已经加载的各页。
    visibleProducts() {
      return this.savedOnly ? this.filteredFavorites.slice(0, this.savedLimit) : this.catalogItems
    },
    resultCount() {
      return this.savedOnly ? this.filteredFavorites.length : this.catalogTotal
    },
    moreLabel() {
      if (this.moreState === 'loading') return '正在加载…'
      return this.moreState === 'error' ? '加载失败，点击重试' : '加载更多商品'
    },
    emptyHeading() {
      if (this.savedOnly && !this.items.length) return '还没有收藏商品'
      return this.query ? '没有找到相关商品' : '这个分类暂时没有商品'
    },
    emptyHint() {
      if (this.savedOnly && !this.items.length) return '轻点商品上的爱心，就能在这里找到它。'
      return this.query ? '可以换个品名搜索，或浏览其他品类。' : '切换分类，看看其他游戏与周边。'
    }
  },
  /**
   * 从站内链接还原分类、关键词和收藏模式。
   * @param {object} [options] 路由参数 id 为分类代码，q 为关键词，saved=1 表示我的收藏
   */
  onLoad(options = {}) {
    this.selected = categories.some(item => item.id === options.id) ? options.id : ''
    this.query = (options.q || '').trim()
    this.savedOnly = options.saved === '1'
  },
  // 重进页面时从后端确认可售状态，保留当前分类、关键词与排序。
  onShow() {
    if (this.savedOnly) this.loadItems()
    else this.refreshResults()
  },
  methods: {
    // 筛选条件变化后，收藏收回到首批条数，目录重新请求第一页。
    refreshResults() {
      if (this.savedOnly) this.savedLimit = pageSize
      else this.searchCatalog({ q: this.query, category: this.selected, sort: this.sortOptions[this.sortIndex].id })
    },
    /**
     * 切换分类筛选条件。
     * @param {string} id 分类代码，空串表示全部商品
     */
    selectCategory(id) {
      if (this.selected === id) return
      this.selected = id
      this.refreshResults()
    },
    /**
     * 将选择器的下标对应到服务端支持的排序方式。
     * @param {object} event uni-app 选择器事件，detail.value 为选项下标
     */
    selectSort(event) {
      const index = Number(event.detail.value)
      if (this.sortIndex === index) return
      this.sortIndex = index
      this.refreshResults()
    },
    // 收藏直接展开下一批，商品目录委托给分页查询。
    showMore() {
      if (this.savedOnly) this.savedLimit += pageSize
      else this.loadNextPage()
    },
    /**
     * 收藏按钮确认取消后，同步移除本页对应的卡片。
     * @param {string} id 已取消收藏的商品 ID
     */
    removeItem(id) { this.items = this.items.filter(item => item.id !== id) }
  }
}
</script>

<style scoped>
@import '../../styles/market-interior.css';
.catalog-layout { display: grid; grid-template-columns: 204px minmax(0, 1fr); gap: 30px; align-items: start; }
.category-panel { box-sizing: border-box; padding: 0 9px 9px; border: 2px solid #29263d; border-radius: 4px; background: #fff; box-shadow: 3px 3px 0 #29263d; }
.filter-heading { display: block; padding: 13px 14px; margin: 0 -9px 8px; border-bottom: 2px solid #29263d; background: #e5dafb; color: #302842; font-family: 'SavePixel', sans-serif; font-weight: 700; font-size: 15px; }
.category-list { display: flex; flex-direction: column; gap: 3px; }
.category-option { display: flex; align-items: center; gap: 10px; width: 100%; padding: 7px; border: 2px solid transparent; border-radius: 3px; font-size: 14px; color: #494054; }
.category-art { width: 33px; height: 33px; display: flex; align-items: center; justify-content: center; border-radius: 2px; flex-shrink: 0; }
.category-art image { width: 25px; height: 25px; image-rendering: pixelated; }
.category-option:first-child .category-art image { width: 18px; height: 18px; }
.category-option.selected { background: #d8f78d; border-color: #29263d; font-weight: 700; color: #29263d; }
.results { min-width: 0; }
.result-head { display: flex; align-items: center; justify-content: space-between; gap: 10px; margin-bottom: 18px; }
.result-count { display: block; margin-top: 5px; font-size: 13px; color: #736b80; }
.sort-option { display: flex; flex-shrink: 0; align-items: center; gap: 8px; padding: 7px 11px; border: 1.5px solid #383049; border-radius: 3px; background: #fff; font-size: 12px; }
.sort-option image { width: 12px; height: 12px; }
.catalog-grid { display: grid; grid-template-columns: repeat(3, minmax(0, 1fr)); gap: 21px 18px; }
.load-more { grid-column: 1/-1; justify-self: center; }
.no-results { min-height: 240px; display: flex; align-items: center; justify-content: center; flex-direction: column; text-align: center; border: 2px dashed #b2a5cc; border-radius: 4px; background: #eee8f8; padding: 22px 14px; }
.no-results image { width: 38px; height: 38px; margin-bottom: 15px; }
.empty-heading { font-family: 'SavePixel',sans-serif; font-weight: 700; font-size: 21px; }
.no-results .market-action { margin-top: 16px; }
@media (max-width: 1000px) {
  .catalog-layout { grid-template-columns: 168px minmax(0, 1fr); gap: 20px; }
  .catalog-grid { gap: 16px 12px; }
}
@media (max-width: 820px) and (min-width: 721px) {
  .catalog-grid { grid-template-columns: repeat(2, minmax(0, 1fr)); }
}
@media (max-width: 720px) {
  .catalog-layout { display: block; }
  .filter-heading { display: none; }
  .category-panel { margin: 0 -16px 20px; padding: 0; border: 0; box-shadow: none; background: transparent; }
  .category-list { flex-direction: row; gap: 7px; overflow-x: auto; scrollbar-width: none; padding: 2px 16px; }
  .category-list::-webkit-scrollbar { display: none; }
  .category-option { width: auto; flex-shrink: 0; padding: 4px 9px 4px 4px; gap: 5px; border: 1.5px solid #9b91ae; border-radius: 3px; background: #fff; font-size: 12px; }
  .category-option.selected { border-color: #29263d; background: #d8f78d; }
  .category-art { width: 26px; height: 26px; }
  .category-art image { width: 20px; height: 20px; }
  .category-option:first-child .category-art image { width: 15px; height: 15px; }
  .result-head { margin-bottom: 13px; }
  .catalog-grid { grid-template-columns: repeat(2, minmax(0, 1fr)); }
}
</style>
