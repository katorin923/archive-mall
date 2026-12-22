<template>
  <view class="market-page">
    <SiteHeader />
    <view class="market-shell sp-shell">
      <view class="crumbs">
        <shop-link :url="accountPages.account">我的</shop-link>
        <text class="crumb-separator">/</text><text class="crumb-current">账号设置</text>
      </view>
      <view class="page-heading"><text class="page-title">账号设置</text></view>
      <view class="settings-body">
        <view v-if="state === 'passwordChanged'" class="settings-card success-panel" role="status">
          <text>密码已修改，请使用新密码重新登录。</text>
          <shop-link class="market-action" url="/pages/login/index?next=settings">重新登录</shop-link>
        </view>
        <MemberListStatus v-else-if="state !== 'ready'" :state="state" name="账号设置" next="settings" @retry="loadSettings" />
        <view v-else>
          <view class="settings-card settings-list">
            <shop-link class="setting-row address-link" :url="accountPages.addresses">
              <view class="setting-icon"><image src="/static/market/icons/location.svg" mode="aspectFit" /></view>
              <text>我的地址</text><text class="chevron"></text>
            </shop-link>
            <view v-for="item in bindings" :key="item.name" class="setting-row" aria-disabled="true">
              <view class="setting-icon"><image :src="item.icon" mode="aspectFit" /></view>
              <text>{{ item.name }}</text><text class="unavailable">暂未开放</text>
            </view>
          </view>
          <form v-if="role === 'customer'" class="settings-card password-form" @submit="submitPassword">
            <text class="section-name">修改密码</text>
            <label>当前密码<input v-model="currentPassword" password :maxlength="-1" :disabled="saving" placeholder="请输入当前密码" /></label>
            <label>新密码<input v-model="newPassword" password :maxlength="-1" :disabled="saving" placeholder="请输入 8–16 个字符" confirm-type="done" @confirm="submitPassword" /></label>
            <text class="password-hint">修改后，所有设备都需要重新登录。</text>
            <text v-if="passwordError" class="password-error" role="alert">{{ passwordError }}</text>
            <button class="market-action" form-type="submit" :disabled="saving" :loading="saving">确认修改</button>
          </form>
        </view>
      </view>
    </view>
    <SiteTabs active="account" />
  </view>
</template>

<script>
import SiteHeader from '@/components/SiteHeader.vue'
import SiteTabs from '@/components/SiteTabs.vue'
import MemberListStatus from '@/components/MemberListStatus.vue'
import { accountPages, changePassword, currentAccount, LoginRequired, validPassword } from '@/data/account.js'

export default {
  components: { SiteHeader, SiteTabs, MemberListStatus },
  data() {
    return {
      accountPages,
      state: 'loading',
      loadVersion: 0,
      role: '',
      currentPassword: '',
      newPassword: '',
      passwordError: '',
      saving: false,
      // 模板用这些名称和图标展示可绑定的联系方式。
      bindings: [
        { name: '绑定手机号', icon: '/static/market/icons/phone.svg' },
        { name: '绑定邮箱', icon: '/static/market/icons/mail.svg' }
      ]
    }
  },
  // 从登录页返回时重新判断是否可以展示账号设置。
  onShow() { this.loadSettings() },
  onHide() { this.clearForm() },
  methods: {
    clearForm() {
      this.currentPassword = ''
      this.newPassword = ''
      this.passwordError = ''
    },
    // 只采用最近一次账号查询的结果，避免多次进入页面时的旧响应覆盖当前状态。
    async loadSettings() {
      const version = ++this.loadVersion
      this.state = 'loading'
      try {
        const account = await currentAccount()
        if (version !== this.loadVersion) return
        this.role = account?.role || ''
        this.state = account ? 'ready' : 'guest'
      } catch {
        if (version === this.loadVersion) this.state = 'error'
      }
    },
    async submitPassword() {
      if (this.saving) return
      if (!this.currentPassword || !validPassword(this.newPassword)) {
        this.passwordError = this.currentPassword ? '新密码须为 8–16 个字符' : '请输入当前密码'
        return
      }
      this.saving = true
      this.passwordError = ''
      try {
        await changePassword(this.currentPassword, this.newPassword)
        this.clearForm()
        this.loadVersion++
        this.state = 'passwordChanged'
      } catch (error) {
        if (error instanceof LoginRequired) {
          this.clearForm()
          this.state = 'guest'
        } else if (error.statusCode === 422) {
          this.passwordError = '当前密码不正确'
        } else {
          this.passwordError = '修改失败，请重试'
        }
      } finally {
        this.saving = false
      }
    }
  }
}
</script>

<style scoped>
@import '../../styles/market-interior.css';
.settings-body { max-width: 700px; }
.settings-card { border: 2px solid #383049; border-radius: 4px; background: #fff; }
.settings-list { padding: 0 22px; }
.password-form, .success-panel { padding: 22px; }
.password-form { display: block; margin-top: 20px; }
.password-form .section-name { font-size: 21px; }
.password-form label { display: block; margin-top: 16px; font-size: 14px; font-weight: 600; }
.password-form input { height: 44px; margin-top: 6px; padding: 0 12px; border: 1.5px solid #b3a7c0; border-radius: 3px; font-size: 14px; }
.password-hint, .password-error { display: block; margin-top: 10px; font-size: 13px; }
.password-hint { color: #6d647a; }
.password-error { color: #96394c; }
.password-form .market-action { margin-top: 16px; }
.success-panel { display: flex; align-items: flex-start; flex-direction: column; gap: 16px; }
.setting-row { display: flex; align-items: center; gap: 15px; min-height: 80px; border-bottom: 1px solid #e5e0eb; font-size: 16px; }
.setting-row:last-child { border-bottom: 0; }
.setting-icon { display: flex; align-items: center; justify-content: center; width: 38px; height: 38px; border-radius: 3px; background: #f2f0f5; }
.setting-icon image { width: 22px; height: 22px; image-rendering: pixelated; }
.address-link { font-weight: 600; }
.address-link .setting-icon { background: #e8ddfc; }
.setting-row .chevron, .unavailable { margin-left: auto; color: #6d647a; }
.unavailable { font-size: 13px; }
@media (max-width: 720px) {
  .settings-list { padding: 0 15px; }
  .password-form, .success-panel { padding: 16px; }
  .setting-row { min-height: 68px; gap: 12px; }
}
</style>
