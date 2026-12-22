<template>
  <view class="market-page">
    <SiteHeader />
    <view class="market-shell sp-shell">
      <view class="crumbs"><shop-link url="/pages/account/index">个人中心</shop-link><text>/</text><text>我的订单</text></view>
      <view class="page-heading"><text class="page-title">我的订单</text></view>
      <view class="filters">
        <button v-for="(label, key) in filters" :key="key" :aria-pressed="filter === key" @click="select(key)">{{ label }}</button>
      </view>
      <MemberListStatus v-if="state !== 'ready'" :state="state" name="订单" next="orders" @retry="load(1)" />
      <view v-else class="order-sheet">
        <text v-if="!orders.length">暂无订单</text>
        <shop-link v-for="order in orders" :key="order.orderNo" :url="orderUrl(order.orderNo)" class="order-row">
          <view><text class="state">{{ orderStates[order.status] }}</text><text class="reference">{{ order.orderNo }}</text></view>
          <text class="price">¥{{ money(order.total) }} ›</text>
        </shop-link>
      </view>
      <view v-if="page > 1 || orders.length === 20" class="filters">
        <button :disabled="page <= 1 || state !== 'ready'" @click="load(page-1)">上一页</button>
        <button :disabled="orders.length < 20 || state !== 'ready'" @click="load(page+1)">下一页</button>
      </view>
    </view>
    <SiteTabs active="account" />
  </view>
</template>
<script>
import SiteHeader from '@/components/SiteHeader.vue'
import SiteTabs from '@/components/SiteTabs.vue'
import MemberListStatus from '@/components/MemberListStatus.vue'
import { memberRequest, LoginRequired } from '@/data/account.js'
import { orderStates, orderUrl, money } from '@/data/orders.js'
export default {
  components: { SiteHeader, SiteTabs, MemberListStatus },
  data: () => ({ orderStates, filters: { '': '全部', ...orderStates }, filter: '', orders: [], page: 1, state: 'loading', generation: 0 }),
  onLoad(query) { this.filter = Object.hasOwn(orderStates, query.status) ? query.status : '' },
  onShow() { this.load(this.page) },
  methods: {
    orderUrl, money,
    select(key) { this.filter = key; this.load(1) },
    async load(page) {
      const generation = ++this.generation
      this.state = 'loading'
      this.orders = []
      try {
        const orders = await memberRequest('/api/orders?status=' + this.filter + '&page=' + page, 'GET')
        if (generation !== this.generation) return
        this.orders = orders
        this.page = page
        this.state = 'ready'
      } catch (error) {
        if (generation === this.generation) this.state = error instanceof LoginRequired ? 'guest' : 'error'
      }
    }
  }
}
</script>
<style scoped>
@import '../../styles/market-interior.css';
@import './orders.css';
</style>
