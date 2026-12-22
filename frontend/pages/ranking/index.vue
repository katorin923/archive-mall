<template>
  <view class="board">
    <view class="topline">
      <navigator url="/pages/index/index" open-type="reLaunch">‹ 商店首页</navigator>
      <text>SAVE POINT / TOP 5</text>
    </view>
    <view class="filters">
      <button v-for="item in options" :key="item.id" :class="{ chosen: category === item.id }"
        :disabled="busy" @click="load(item.id)">{{ item.name }}</button>
    </view>
    <view class="panel">
      <view class="headline">
        <text>品牌商品数排行榜</text>
        <text v-if="stats" class="total">在售 {{ total }} 款</text>
      </view>
      <view v-if="busy" class="note">正在查询…</view>
      <view v-else-if="!stats" class="note">加载失败，请检查后端服务后重试。</view>
      <view v-else>
        <view v-for="(row, i) in stats.brands" :key="row._id" class="rank">
          <text class="number">0{{ i + 1 }}</text>
          <view class="brand">
            <view class="line"><text>{{ row._id }}</text><text class="amount">{{ row.count }} 款</text></view>
            <view class="track"><view class="fill" :style="{width: percent(row.count, stats.brands[0].count)}" /></view>
          </view>
        </view>
        <view v-if="stats.brands.length" class="note">
          {{ stats.brands[0]._id }} 占当前在售商品的 {{ percent(stats.brands[0].count, total) }}。按商品款数排名，同款数按品牌名排序，不代表销量。
        </view>
        <view v-else class="note">暂无可排名的品牌。</view>
      </view>
      <view class="query">
        <view v-if="stats">
          <text class="cache" :class="{ hit: cache === 'HIT' }">{{ cache }}</text>
          <text>{{ cache === 'HIT' ? 'Redis 命中' : cache === 'MISS' ? 'MongoDB 聚合并缓存' : '缓存不可用，直接聚合' }}</text>
          <view v-if="cache !== 'BYPASS'" class="ttl">查询时剩余 TTL {{ ttl }} 秒</view>
        </view>
        <button :disabled="busy" @click="load(category)">再次查询</button>
      </view>
    </view>
    <view v-if="stats && total" class="details">
      <view v-if="category === 'all'" class="panel">
        <view class="subtitle">在售分类占比</view>
        <view v-for="row in stats.categories" :key="row._id" class="line stat">
          <text>{{ categoryName(row._id) }}</text><text>{{ row.count }} 款 · {{ percent(row.count, total) }}</text>
        </view>
        <view class="note">{{ categoryName(stats.categories[0]._id) }} 的在售款数最多。</view>
      </view>
      <view class="panel">
        <view class="subtitle">按录入日期统计</view>
        <view v-for="row in stats.days" :key="row._id" class="line stat">
          <text>{{ row._id }}</text><text>{{ row.count }} 款</text>
        </view>
        <view class="note">仅统计当前在售商品，列出最近 7 个有录入记录的日期。集中录入可能来自批量导入。</view>
      </view>
    </view>
  </view>
</template>

<script>
import { categories } from '@/data/market.js'
import { baseUrl } from '@/data/api.js'

export default {
  data() {
    return {
      options: [{ id: 'all', name: '全部' }, ...categories],
      category: 'all', busy: false, stats: null, cache: '', ttl: 0
    }
  },
  computed: {
    total() {
      return this.stats ? this.stats.categories.reduce((sum, row) => sum + row.count, 0) : 0
    }
  },
  onLoad() { this.load('all') },
  methods: {
    categoryName(id) {
      const item = this.options.find(option => option.id === id)
      return item ? item.name : '其他'
    },
    percent(count, base) { return (100 * count / base).toFixed(1) + '%' },
    async load(category) {
      if (this.busy) return
      this.busy = true
      this.category = category
      this.stats = null
      try {
        const result = await uni.request({ url: baseUrl + '/api/products/stats', data: { category }, timeout: 10000 })
        if (result.statusCode !== 200 || !result.data.stats) return
        this.stats = result.data.stats
        this.cache = result.data.cache
        this.ttl = result.data.ttlSeconds
      } catch {
        this.stats = null
      } finally {
        this.busy = false
      }
    }
  }
}
</script>

<style scoped>
.board { max-width: 760px; margin: auto; padding: calc(24px + var(--status-bar-height, 0px)) 14px 44px; }
.topline, .line, .headline, .query { display:flex; align-items:center; justify-content:space-between; gap:8px; }
.topline { font: 16px SavePixel, sans-serif; }
.topline text { font-size:13px; color:#6d539f; }
.filters { display:flex; gap:6px; flex-wrap:wrap; margin:20px 0 14px; }
.board button { background:white; color:#403656; font-size:13px; padding:0 12px; line-height:34px; border:1px solid #cdc3de; border-radius:5px; margin:0; }
.filters .chosen, .query button { background:#302741; color:white; border-color:#302741; }
.panel { background:white; border:2px solid #302741; border-radius:6px; box-shadow:3px 3px #d2c6e7; padding:18px; }
.headline { font:24px SavePixel, sans-serif; margin-bottom:12px; }
.total { background:#dcf9ac; padding:5px 8px; font-size:14px; border-radius:3px; }
.rank { display:flex; gap:14px; align-items:center; padding:11px 0; }
.number { font:21px SavePixel, sans-serif; color:#70559c; }
.brand { flex:1; min-width:0; font-size:15px; font-weight:600; overflow-wrap:anywhere; }
.amount { flex-shrink:0; font-variant-numeric:tabular-nums; }
.track { margin-top:7px; background:#f2eff8; height:9px; }
.fill { height:100%; background:#a58adb; }
.rank:first-child .fill { background:#7250b5; }
.note, .ttl { font-size:13px; line-height:1.6; color:#675e77; margin-top:10px; }
.query { border-top:1px dashed #c8bed9; padding-top:14px; margin-top:16px; font-size:13px; }
.query button { flex-shrink:0; }
.ttl { margin-top:4px; font-size:12px; }
.cache { font-weight:bold; color:#994d09; margin-right:6px; }
.hit { color:#0e714e; }
.details { display:flex; gap:16px; margin-top:18px; }
.details .panel { flex:1; }
.subtitle { font:20px SavePixel, sans-serif; margin-bottom:10px; }
.stat { font-size:14px; padding:6px 0; font-variant-numeric:tabular-nums; }
@media(max-width:600px) {
  .filters button { flex:auto; padding:0 3px; font-size:12px; }
  .panel { padding:14px; }
  .headline { font-size:20px; }
  .details { flex-direction:column; }
}
</style>
