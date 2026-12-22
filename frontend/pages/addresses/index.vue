<template>
  <view class="market-page">
    <SiteHeader />
    <view class="market-shell sp-shell">
      <view class="crumbs">
        <shop-link :url="accountPages.account">我的</shop-link>
        <text class="crumb-separator">/</text>
        <shop-link :url="accountPages.settings">账号设置</shop-link>
        <text class="crumb-separator">/</text>
        <template v-if="editing">
          <button class="plain-control" :disabled="busy" @click="closeForm">我的地址</button>
          <text class="crumb-separator">/</text>
        </template>
        <text class="crumb-current">{{ title }}</text>
      </view>
      <view class="address-book">
        <view class="page-heading book-heading">
          <text class="page-title">{{ title }}</text>
          <button v-if="state === 'ready' && addresses.length && !editing" class="market-action" :disabled="busy" @click="openForm()">新增地址</button>
        </view>
        <MemberListStatus v-if="state !== 'ready'" :state="state" name="我的地址" next="addresses" @retry="loadAddresses" />
        <AddressForm v-else-if="editing" :initial="editing" :busy="busy" :failure="failure" @cancel="closeForm" @save="saveAddress" />
        <view v-else-if="addresses.length" class="address-list">
          <view v-for="address in addresses" :key="address.id" class="address-row">
            <view class="address-copy">
              <view class="recipient-line"><text class="recipient">{{ address.recipient }}</text><text class="phone">{{ address.phone }}</text></view>
              <text class="address-line">{{ address.region }} {{ address.detail }}</text>
            </view>
            <view class="row-actions">
              <MarketCheckbox :model-value="address.preferred" label="设为首选" show-label
                :disabled="busy || address.preferred" @update:modelValue="setPreferred(address)" />
              <button class="plain-control edit" :disabled="busy" @click="openForm(address)">编辑</button>
              <button class="plain-control remove" :disabled="busy" @click="confirmDelete(address)">删除</button>
            </view>
          </view>
        </view>
        <view v-else class="empty-book">
          <view class="location-tile"><image src="/static/market/icons/location.svg" mode="aspectFit" /></view>
          <text class="section-name">还没有收货地址</text>
          <button class="market-action" @click="openForm()">新增地址</button>
        </view>
        <text v-if="failure && !editing" class="list-error" role="alert">{{ failure }}</text>
      </view>
    </view>
    <SiteTabs active="account" />
  </view>
</template>

<script>
import SiteHeader from '@/components/SiteHeader.vue'
import SiteTabs from '@/components/SiteTabs.vue'
import MemberListStatus from '@/components/MemberListStatus.vue'
import AddressForm from '@/components/AddressForm.vue'
import MarketCheckbox from '@/components/MarketCheckbox.vue'
import { accountPages, LoginRequired, memberRequest, sessionKey } from '@/data/account.js'

const addressPath = '/api/addresses'

export default {
  components: { SiteHeader, SiteTabs, MemberListStatus, AddressForm, MarketCheckbox },
  data() {
    return { accountPages, addresses: [], state: 'loading', editing: null, busy: false, failure: '', ownerSession: '', loadVersion: 0 }
  },
  computed: {
    title() {
      if (!this.editing) return '我的地址'
      return this.editing.id ? '编辑地址' : '新增地址'
    }
  },
  // 同一会话返回页面时保留正在编辑的草稿，切换账号后重新读地址簿。
  onShow() {
    if ((this.editing || this.busy) && this.ownerSession === uni.getStorageSync(sessionKey)) return
    this.loadAddresses()
  },
  // 表单打开时优先返回列表，写请求进行中则暂时拦截返回操作。
  onBackPress() {
    if (!this.editing) return false
    if (!this.busy) this.closeForm()
    return true
  },
  methods: {
    // 记录请求所属会话和版本，防止旧响应覆盖新一轮加载。
    async loadAddresses() {
      const version = ++this.loadVersion
      this.ownerSession = uni.getStorageSync(sessionKey)
      this.addresses = []
      this.closeForm()
      this.state = 'loading'
      try {
        const rows = await memberRequest(addressPath, 'GET')
        if (version !== this.loadVersion) return
        this.addresses = rows
        this.state = 'ready'
      } catch (error) {
        if (version === this.loadVersion) this.state = error instanceof LoginRequired ? 'guest' : 'error'
      }
    },
    /**
     * 打开列表上方的地址表单。
     * @param {object} [address] 编辑时传已有地址，新增时使用空对象
     */
    openForm(address = {}) {
      if (this.busy) return
      if (this.ownerSession !== uni.getStorageSync(sessionKey)) return this.loadAddresses()
      this.failure = ''
      this.editing = address
      uni.pageScrollTo({ scrollTop: 0, duration: 0 })
    },
    // 离开表单时一起清掉上次的保存失败提示。
    closeForm() {
      this.editing = null
      this.failure = ''
    },
    /**
     * 根据正在编辑的地址是否已有编号，选择新增或更新接口。
     * @param {object} data 表单已校验的收货信息
     */
    saveAddress(data) {
      const id = this.editing.id
      return this.writeAddress(id ? 'PUT' : 'POST', id ? addressPath + '/' + id : addressPath, data, '地址已保存')
    },
    /**
     * 请求服务端切换首选项，保存成功后重新读取列表和勾选状态。
     * @param {object} address 用户勾选的地址
     */
    setPreferred(address) {
      if (address.preferred) return
      return this.writeAddress('PUT', addressPath + '/' + address.id + '/preferred', undefined, '首选地址已更新')
    },
    /**
     * 弹窗确认后复核地址仍在当前列表中，再提交删除。
     * @param {object} address 用户准备移除的地址
     */
    confirmDelete(address) {
      if (this.busy) return
      uni.showModal({
        title: '删除地址',
        content: '确定删除「' + address.recipient + '」的这条收货地址吗？',
        confirmText: '删除',
        confirmColor: '#a32e46',
        success: result => {
          if (result.confirm && this.addresses.includes(address)) this.writeAddress('DELETE', addressPath + '/' + address.id, undefined, '地址已删除')
        }
      })
    },
    /**
     * 统一提交地址写操作。保存成功或地址已被移除时重新读取列表与首选状态。
     * @param {string} method 对应新增、修改或删除的 HTTP 方法
     * @param {string} path 本次地址操作的接口路径
     * @param {object|undefined} data 收货信息，仅新增和编辑时发送
     * @param {string} message 请求成功时展示的提示
     */
    async writeAddress(method, path, data, message) {
      if (this.busy || this.state !== 'ready') return
      if (this.ownerSession !== uni.getStorageSync(sessionKey)) return this.loadAddresses()
      this.busy = true
      this.failure = ''
      try {
        await memberRequest(path, method, data)
        uni.showToast({ title: message, icon: 'success' })
        await this.loadAddresses()
      } catch (error) {
        if (error instanceof LoginRequired || this.ownerSession !== uni.getStorageSync(sessionKey)) {
          await this.loadAddresses()
        } else if (error.statusCode === 404) {
          await this.loadAddresses()
          uni.showToast({ title: '地址已移除，列表已刷新', icon: 'none' })
        } else {
          if (!this.editing) await this.loadAddresses()
          this.failure = method === 'DELETE' ? '删除失败，请重试' : '保存失败，请检查后重试'
        }
      } finally {
        this.busy = false
      }
    }
  }
}
</script>

<style scoped>
@import '../../styles/market-interior.css';
.address-book { max-width: 760px; }
.book-heading, .address-row { display: flex; align-items: center; justify-content: space-between; gap: 16px; }
.address-list { padding: 0 22px; border: 2px solid #383049; border-radius: 4px; background: #fff; }
.address-row { padding: 20px 0; border-bottom: 1px solid #e5e0eb; }
.address-row:last-child { border: 0; }
.address-copy { min-width: 0; overflow-wrap: anywhere; }
.recipient-line { display: flex; flex-wrap: wrap; align-items: baseline; gap: 4px 14px; }
.recipient { font-size: 17px; font-weight: 650; }
.phone, .address-line { font-size: 14px; }
.phone { color: #63586e; }
.address-line { display: block; margin-top: 7px; line-height: 1.6; white-space: pre-line; }
.row-actions { display: flex; flex: none; align-items: center; gap: 4px; line-height: 20px; }
.row-actions button { display: inline-flex; align-items: center; justify-content: center; min-height: 44px; padding: 0 10px; font-size: 14px; line-height: inherit; }
.edit { color: #58318f; }
.remove, .list-error { color: #9a2d40; }
.list-error { display: block; margin-top: 14px; font-size: 14px; }
.empty-book { display: flex; flex-direction: column; align-items: center; gap: 18px; padding: 38px 16px; border: 2px solid #383049; border-radius: 4px; background: #efe8fb; }
.location-tile { display: flex; align-items: center; justify-content: center; width: 50px; height: 50px; border: 2px solid #383049; border-radius: 3px; box-shadow: 2px 2px 0 #383049; background: #d8f78d; }
.location-tile image { width: 30px; height: 30px; image-rendering: pixelated; }
@media (max-width: 560px) {
  .address-list { padding: 0 15px; }
  .address-row { flex-direction: column; align-items: stretch; gap: 4px; padding: 15px 0 5px; }
  .row-actions { align-self: flex-end; }
}
</style>
