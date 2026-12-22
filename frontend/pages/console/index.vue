<template>
  <view class="market-page staff-page" @click="dismissMenu">
    <view v-if="actor" class="console-header">
      <view class="sp-shell header-inner">
        <view class="console-brand"><shop-link url="/pages/account/index" aria-label="返回个人中心"><image class="brand-icon" src="/static/market/icons/brand.svg" mode="aspectFit" /></shop-link><text>员工控制台</text></view>
        <view class="identity"><text>{{ actor.name }} · {{ actor.role === 'admin' ? '管理员' : '补货员' }}</text>
          <button class="sign-out" role="button" tabindex="0" :disabled="busy" @click="logout">退出登录</button></view>
      </view>
    </view>
    <SiteHeader v-else />
    <view class="market-shell sp-shell">
      <view v-if="!actor" class="crumbs"><shop-link url="/pages/account/index">个人中心</shop-link><text>/</text><text>员工控制台</text></view>
      <view v-if="checking" class="sheet">正在确认登录身份…</view>
      <view v-else-if="!actor" class="sheet login-sheet">
        <text class="section-name">员工登录</text>
        <form @submit="login">
          <label>账号<input v-model="username" placeholder="请输入员工账号" :maxlength="64" /></label>
          <label>密码<input v-model="password" password placeholder="请输入密码" :maxlength="64" @confirm="login" /></label>
          <button class="market-action" form-type="submit" :disabled="busy">登录控制台</button>
        </form>
        <text v-if="message" class="notice" role="status">{{ message }}</text>
      </view>
      <template v-else>
        <text v-if="message" class="notice" role="status">{{ message }}</text>
        <template v-if="active === 'staff' && actor.role === 'admin'">
          <ConsoleNav active="staff" admin @select="active = $event" />
          <StaffAccounts @expired="refresh" />
        </template>
        <template v-else-if="active === 'orders' && actor.role === 'admin'">
          <ConsoleNav active="orders" admin @select="active = $event" />
          <StaffOrders @expired="refresh" />
        </template>
        <StaffProducts v-else ref="products" :key="active" :actor="actor" :trash="active === 'trash'" @select="active = $event" @expired="refresh" />
      </template>
    </view>
  </view>
</template>

<script>
import SiteHeader from '@/components/SiteHeader.vue'
import ConsoleNav from './ConsoleNav.vue'
import StaffProducts from './StaffProducts.vue'
import StaffAccounts from './StaffAccounts.vue'
import StaffOrders from './StaffOrders.vue'
import { accountRequest, endSession, LoginRequired, setSession } from '@/data/account.js'
import { consoleRequest } from './requests.js'

export default {
  components: { SiteHeader, ConsoleNav, StaffProducts, StaffAccounts, StaffOrders },
  data: () => ({ actor: null, username: '', password: '', message: '', active: 'products', busy: false, checking: true }),
  onShow() { this.refresh() },
  onHide() { this.actor = null; this.password = '' },
  // #ifdef H5
  mounted() { this.$el.addEventListener('keydown', this.handleKey) },
  beforeUnmount() { this.$el.removeEventListener('keydown', this.handleKey) },
  // #endif
  methods: {
    dismissMenu() { this.$refs.products?.dismissMenu() },
    handleKey(event) {
      // #ifdef H5
      if (event.key === 'Escape') this.$refs.products?.dismissMenu(true)
      if (['Enter', ' '].includes(event.key) && event.target.matches('uni-button[tabindex="0"]:not([disabled])')) {
        event.preventDefault()
        if (!event.repeat) event.target.click()
      }
      // #endif
    },
    async refresh() {
      this.actor = null
      this.checking = true
      this.message = ''
      try {
        this.actor = await consoleRequest('/me')
        if (this.active === 'staff' && this.actor.role !== 'admin') this.active = 'products'
      } catch (e) {
        if (e.statusCode === 403) this.message = '此入口仅供管理员和补货员使用'
        else if (!(e instanceof LoginRequired)) this.message = '身份读取失败，请重新登录'
      } finally { this.checking = false }
    },
    async login() {
      if (this.busy) return
      if (!this.username.trim() || !this.password) { this.message = '请输入账号和密码'; return }
      this.busy = true
      try {
        const result = await accountRequest('/api/login', 'POST', { username: this.username.trim(), password: this.password, entry: 'staff' })
        this.password = ''
        if (result.statusCode === 403) { this.message = '此入口仅供管理员和补货员使用'; return }
        if (result.statusCode === 401) { this.message = '账号或密码错误，或账号已停用'; return }
        const key = Object.keys(result.header || {}).find(k => k.toLowerCase() === 'x-auth-token')
        if (result.statusCode !== 204 || !key) throw new Error()
        setSession(result.header[key])
        await this.refresh()
      } catch { this.message = '登录未完成，请重试' }
      finally { this.busy = false }
    },
    async logout() {
      if (this.busy) return
      this.busy = true
      try { await endSession(); this.actor = null; this.username = ''; this.message = ''; this.active = 'products' }
      catch { this.message = '退出失败，请重试' }
      finally { this.busy = false }
    }
  }
}
</script>

<style scoped>
@import '../../styles/market-interior.css';
@import './console.css';
.staff-page { background-color: #f8f7fc; background-image: radial-gradient(#dfd7e9 .8px, transparent .9px); background-size: 24px 24px; }
.staff-page .sp-shell { width: calc(100% - clamp(32px, 4vw, 60px)); max-width: 1520px; }
.console-header { padding-top: var(--status-bar-height, 0px); border-bottom: 2px solid #373044; background: #f5f0fc; }
.header-inner, .console-brand, .identity { display: flex; align-items: center; gap: 12px; }
.header-inner { min-height: 58px; justify-content: space-between; }
.console-brand { flex-shrink: 0; font: 700 30px/1.2 SavePixel, sans-serif; }
.brand-icon { display: block; width: 35px; height: 35px; }
.identity { justify-content: flex-end; flex-wrap: wrap; gap: 2px 12px; font-size: 14px; font-weight: 600; overflow-wrap: anywhere; }
.sign-out { width: auto; margin: 0; padding: 3px; background: transparent; color: #65596f; font-size: 12px; line-height: 1.5; }
@media (max-width: 650px) {
  .header-inner { min-height: 54px; }
  .console-brand { gap: 6px; font-size: 20px; }
  .brand-icon { width: 28px; height: 28px; }
  .identity { font-size: 12px; }
}
</style>
