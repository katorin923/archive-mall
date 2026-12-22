<template>
  <view class="market-page">
    <SiteHeader />
    <view class="market-shell sp-shell">
      <view class="crumbs">
        <shop-link url="/pages/index/index" open-type="reLaunch">首页</shop-link>
        <text class="crumb-separator">/</text><text class="crumb-current">我的</text>
      </view>
      <view class="page-heading"><text class="page-title">个人中心</text></view>
      <view class="profile-banner">
        <view class="avatar"><image :src="username ? '/static/market/icons/user-active.svg' : '/static/market/illustrations/guest.svg'" mode="aspectFit" /></view>
        <view class="profile-info" aria-live="polite">
          <text class="section-name">{{ profileTitle }}</text>
          <text v-if="status === 'ready'" class="page-caption">{{ username ? '已登录' : '登录后查看你的收藏和购物袋' }}</text>
        </view>
        <button v-if="status === 'error'" class="market-action login-action" @click="loadAccount">重新加载</button>
        <view v-else-if="status === 'ready' && username" class="profile-actions">
          <shop-link class="market-action login-action settings-action" :url="accountPages.settings">账号设置</shop-link>
          <button class="market-action login-action" :disabled="signingOut" @click="logout">{{ signingOut ? '正在退出…' : '退出登录' }}</button>
        </view>
        <shop-link v-else-if="status === 'ready'" class="market-action login-action" url="/pages/login/index?next=account">登录 / 注册</shop-link>
      </view>

      <view class="dashboard">
        <view class="account-panel">
          <view class="section-head">
            <text class="section-name">我的订单</text>
            <shop-link class="more-link" :url="username ? accountPages.orders : '/pages/login/index?next=orders'">全部订单<text class="chevron"></text></shop-link>
          </view>
          <view class="order-states">
            <shop-link v-for="item in orderStates" :key="item.state" :url="username ? accountPages.orders + '?status=' + item.state : '/pages/login/index?next=orders'" class="order-state">
              <view class="order-icon"><image :src="item.icon" mode="aspectFit" /></view>
              <text>{{ item.name }}</text>
            </shop-link>
          </view>
        </view>
        <view class="account-panel services-panel">
          <text class="section-name">常用入口</text>
          <shop-link v-for="entry in shortcuts" :key="entry.name" :url="entry.next && !username ? '/pages/login/index?next=' + entry.next : entry.url" class="service-link">
            <image :src="entry.icon" mode="aspectFit" /><text>{{ entry.name }}</text><text class="chevron"></text>
          </shop-link>
        </view>
      </view>
      <view v-if="picks.length" class="recommendations">
        <view class="section-head">
          <text class="section-name">你可能喜欢</text>
          <shop-link class="more-link" url="/pages/category/index">全部商品<text class="chevron"></text></shop-link>
        </view>
        <view class="recommendation-grid"><MarketProduct v-for="item in picks" :key="item.id" :product="item" /></view>
      </view>
    </view>
    <SiteTabs active="account" />
  </view>
</template>

<script>
import SiteHeader from '@/components/SiteHeader.vue'
import SiteTabs from '@/components/SiteTabs.vue'
import MarketProduct from '@/components/MarketProduct.vue'
import { products, loadProducts } from '@/data/market.js'
import { accountPages, currentUsername, endSession } from '@/data/account.js'

export default {
  components: { SiteHeader, SiteTabs, MarketProduct },
  data() {
    return {
      accountPages,
      username: '',
      status: 'loading',
      signingOut: false,
      loadVersion: 0,
      orderStates: [
        { state: 'PENDING_PAYMENT', name: '待付款', icon: '/static/market/icons/clock.svg' },
        { state: 'PENDING_SHIPMENT', name: '待发货', icon: '/static/market/icons/package.svg' },
        { state: 'PENDING_RECEIPT', name: '待收货', icon: '/static/market/icons/truck.svg' },
        { state: 'COMPLETED', name: '已完成', icon: '/static/market/icons/bag.svg' },
        { state: 'CLOSED', name: '已关闭', icon: '/static/market/icons/clock.svg' }
      ],
      shortcuts: [
        { name: '我的收藏', icon: '/static/market/icons/heart.svg', url: accountPages.saved, next: 'saved' },
        { name: '购物袋', icon: '/static/market/icons/bag.svg', url: accountPages.bag, next: 'bag' },
        { name: '我的地址', icon: '/static/market/icons/location.svg', url: accountPages.addresses, next: 'addresses' }
      ]
    }
  },
  computed: {
    // 个人中心从共享目录末尾取四件商品作为推荐。
    picks() { return products.value.slice(-4) },
    // 查询尚未完成时保留加载或错误提示，查询成功后才能区分用户名和访客。
    profileTitle() {
      if (this.status === 'loading') return '正在读取账户…'
      if (this.status === 'error') return '账户信息加载失败'
      return this.username || '访客玩家'
    }
  },
  // 从登录页或其他页面返回时重新确认身份，同时刷新推荐商品来源。
  onShow() {
    this.loadAccount()
    loadProducts()
  },
  methods: {
    // 多次显示页面时请求可能交错，仅最近一次查询可以更新资料区。
    async loadAccount() {
      if (this.signingOut) return
      const version = ++this.loadVersion
      this.username = ''
      this.status = 'loading'
      try {
        const username = await currentUsername()
        if (version !== this.loadVersion) return
        this.username = username
        this.status = 'ready'
      } catch {
        if (version === this.loadVersion) this.status = 'error'
      }
    },
    // 退出期间合并重复点击，退出成功后按当前会话重新加载资料。
    async logout() {
      if (this.signingOut) return
      this.signingOut = true
      try {
        await endSession()
      } catch {
        uni.showToast({ title: '退出失败，请重试', icon: 'none' })
        return
      } finally {
        this.signingOut = false
      }
      await this.loadAccount()
    }
  }
}
</script>

<style scoped>
@import '../../styles/market-interior.css';
.profile-banner { display: flex; align-items: center; gap: 20px; padding: 30px; border: 2px solid #29263d; border-radius: 4px; box-shadow: 4px 4px 0 #29263d; background: #ded3f8; }
.profile-info { flex: 1; min-width: 0; }
.profile-info .section-name { overflow-wrap: anywhere; }
.profile-info .page-caption { color: #57506b; }
.profile-actions { display: flex; flex-shrink: 0; align-items: center; gap: 10px; }
.settings-action { background: #fff; color: #49306e; }
.avatar { display: flex; align-items: center; justify-content: center; width: 70px; height: 70px; flex-shrink: 0; border: 2px solid #29263d; border-radius: 3px; background: #d8f78d; box-shadow: 2px 2px 0 #29263d; }
.avatar image { width: 48px; height: 48px; image-rendering: pixelated; }
.dashboard { display: grid; grid-template-columns: 1.35fr 1fr; gap: 20px; margin-top: 23px; }
.account-panel { padding: 24px; background: #fff; border: 2px solid #383049; border-radius: 4px; }
.account-panel .section-name { font-size: 21px; }
.order-states { display: grid; grid-template-columns: repeat(5, minmax(0, 1fr)); margin-top: 28px; }
.order-note { color: #6d6880; font-size: 13px; }
.order-state { display: flex; align-items: center; flex-direction: column; gap: 10px; font-size: 14px; }
.order-icon { display: flex; align-items: center; justify-content: center; width: 46px; height: 46px; border: 1.5px solid #796c8d; border-radius: 3px; background: #ece3ff; }
.order-state:nth-child(2) .order-icon { background: #ffe0ba; }
.order-state:nth-child(3) .order-icon { background: #d9e7ff; }
.order-state:nth-child(4) .order-icon { background: #e3f5b4; }
.order-icon image { width: 24px; height: 24px; }
.services-panel > .section-name { margin-bottom: 8px; }
.service-link { display: flex; align-items: center; gap: 11px; padding: 12px 2px; border-bottom: 1px solid #e5e0eb; font-size: 14px; }
.service-link:last-child { border: 0; padding-bottom: 0; }
.service-link image { width: 18px; height: 18px; }
.service-link .chevron { margin-left: auto; color: #766b82; }
@media (max-width: 720px) {
  .profile-banner { gap: 12px; padding: 20px 12px; }
  .avatar { width: 44px; height: 44px; }
  .avatar image { width: 34px; height: 34px; }
  .profile-info .section-name { font-size: 19px; }
  .profile-info .page-caption { max-width: 145px; margin-top: 4px; font-size: 11px; }
  .login-action { padding: 0 11px; min-height: 36px; font-size: 12px; flex-shrink: 0; }
  .dashboard { grid-template-columns: minmax(0, 1fr); gap: 13px; margin-top: 16px; }
  .account-panel { padding: 16px; }
  .order-states { margin-top: 15px; }
  .order-state { gap: 6px; font-size: 12px; }
  .order-icon { width: 39px; height: 39px; }
  .order-icon image { width: 21px; height: 21px; }
}
@media (max-width: 380px) {
  .profile-banner { flex-wrap: wrap; }
  .profile-actions { width: 100%; justify-content: flex-end; }
}
</style>
