<template>
  <view class="address-panel">
    <view class="address-heading">
      <image src="/static/market/icons/location.svg" mode="aspectFit" aria-hidden="true" />
      <text class="section-name">{{ editing ? '新增收货地址' : mode === 'choose' ? '选择收货地址' : '收货地址' }}</text>
    </view>

    <MemberListStatus v-if="state !== 'ready'" :state="state" name="收货地址" next="action" @retry="load(mode)" />
    <AddressForm v-else-if="editing" embedded :initial="{}" :busy="mode === 'saving'" :failure="failure"
      @cancel="mode = 'summary'" @save="saveAddress" />
    <template v-else>
      <view v-if="mode === 'choose'" class="address-options">
        <button v-for="address in addresses" :key="address.id" class="plain-control address-option"
          role="button" tabindex="0" :aria-pressed="address.id === currentAddress?.id" :class="{ selected: address.id === currentAddress?.id }"
          @click="chooseAddress(address)" @keydown.enter.prevent="chooseAddress(address)"
          @keydown.space.prevent @keyup.space.prevent="chooseAddress(address)">
          <view class="contact">
            <text class="recipient">{{ address.recipient }}</text><text class="phone">{{ address.phone }}</text>
            <text v-if="address.preferred" class="preferred-label">首选</text>
            <text v-if="address.id === currentAddress?.id" class="current-label">当前</text>
          </view>
          <text class="street">{{ address.region }} {{ address.detail }}</text>
        </button>
      </view>
      <view v-else-if="currentAddress" class="current-address" aria-live="polite">
        <view class="contact">
          <text class="recipient">{{ currentAddress.recipient }}</text><text class="phone">{{ currentAddress.phone }}</text>
          <text v-if="currentAddress.preferred" class="preferred-label">首选</text>
        </view>
        <text class="street">{{ currentAddress.region }} {{ currentAddress.detail }}</text>
      </view>
      <text v-else class="no-address">还没有收货地址</text>

      <view class="address-actions">
        <button v-if="currentAddress" class="plain-control switch" role="button" tabindex="0"
          :aria-expanded="mode === 'choose'" @click="toggleChoices" @keydown.enter.prevent="toggleChoices"
          @keydown.space.prevent @keyup.space.prevent="toggleChoices">{{ mode === 'choose' ? '取消切换' : '切换地址' }}</button>
        <button class="plain-control add" role="button" tabindex="0" @click="openForm"
          @keydown.enter.prevent="openForm" @keydown.space.prevent @keyup.space.prevent="openForm">新增地址</button>
      </view>
    </template>
  </view>
</template>

<script>
import AddressForm from '@/components/AddressForm.vue'
import MemberListStatus from '@/components/MemberListStatus.vue'
import { LoginRequired, memberRequest, sessionKey } from '@/data/account.js'

const addressPath = '/api/addresses'

export default {
  components: { AddressForm, MemberListStatus },
  props: { modelValue: Object },
  emits: ['update:modelValue'],
  data() {
    // selectedId 记录本次结算的选择，ownerSession 决定这份选择属于哪次登录。
    return {
      addresses: [], state: 'loading', mode: 'summary', failure: '',
      ownerSession: null, requestVersion: 0, selectedId: null
    }
  },
  computed: {
    // 账单持有当前地址，新增和保存期间共用同一张表单以保留输入。
    currentAddress() { return this.modelValue },
    editing() { return this.mode === 'add' || this.mode === 'saving' }
  },
  mounted() {
    // 结算页可以停留在同一实例中，登录状态变化时重新解析可用地址。
    uni.$on('session-changed', this.refresh)
    this.refresh()
  },
  beforeUnmount() {
    uni.$off('session-changed', this.refresh)
    // 让离开页面前发出的请求失效，避免晚到的响应回写账单。
    this.requestVersion++
  },
  methods: {
    // 页面重新显示时，同一会话下保留未提交的表单和正在进行的加载。
    refresh() {
      if (this.ownerSession === uni.getStorageSync(sessionKey) && (this.editing || this.state === 'loading')) return
      return this.load('summary')
    },
    /**
     * 根据展示模式读取当前地址或整份地址簿。会话变化时先清空上个账号的选择。
     * @param {string} mode 选择列表用 choose，当前地址摘要用 summary
     */
    async load(mode) {
      const session = uni.getStorageSync(sessionKey)
      if (session !== this.ownerSession) {
        this.ownerSession = session
        this.addresses = []
        this.selectedId = null
        this.$emit('update:modelValue', null)
      }
      const version = ++this.requestVersion
      this.state = 'loading'
      this.mode = mode
      try {
        const query = this.selectedId == null ? '' : '?id=' + this.selectedId
        const result = await memberRequest(mode === 'choose' ? addressPath : addressPath + '/current' + query, 'GET')
        if (version !== this.requestVersion) return
        if (mode === 'choose') {
          this.addresses = result
          const current = result.find(row => row.id === this.selectedId) || result.find(row => row.preferred)
          this.$emit('update:modelValue', current || null)
          if (!result.length) this.mode = 'summary'
        } else {
          this.$emit('update:modelValue', result || null)
        }
        this.state = 'ready'
      } catch (error) {
        if (version !== this.requestVersion) return
        this.addresses = []
        this.state = error instanceof LoginRequired ? 'guest' : 'error'
      }
    },
    // 展开时读取最新地址簿，收起时保留当前结算地址。
    toggleChoices() {
      if (this.mode === 'choose') this.mode = 'summary'
      else this.load('choose')
    },
    /**
     * 将选中地址写回本次账单，账号的首选标记由地址簿页维护。
     * @param {object} address 用户点选或刚保存的完整地址
     */
    chooseAddress(address) {
      this.selectedId = address.id
      this.$emit('update:modelValue', address)
      this.mode = 'summary'
    },
    // 新一轮录入从空的错误提示开始。
    openForm() {
      this.failure = ''
      this.mode = 'add'
    },
    /**
     * 将新地址存入当前账号，并在请求仍属于本页面时选作本次收货地址。
     * @param {object} data 地址表单校验后的四个收货字段
     */
    async saveAddress(data) {
      if (this.mode !== 'add') return
      if (this.ownerSession !== uni.getStorageSync(sessionKey)) return this.refresh()
      const version = this.requestVersion
      this.mode = 'saving'
      this.failure = ''
      try {
        const created = await memberRequest(addressPath, 'POST', data)
        if (version === this.requestVersion) this.chooseAddress(created)
      } catch (error) {
        if (version !== this.requestVersion) return
        if (error instanceof LoginRequired || this.ownerSession !== uni.getStorageSync(sessionKey)) return this.load('summary')
        this.mode = 'add'
        this.failure = '保存失败，请检查后重试'
      }
    }
  }
}
</script>

<style scoped>
@import '../styles/market-interior.css';
.address-panel { padding: 18px 20px; border: 2px solid #383049; border-radius: 4px; background: #fff; overflow-wrap: anywhere; }
.address-heading { display: flex; align-items: center; gap: 10px; margin-bottom: 18px; padding-bottom: 18px; border-bottom: 1px solid #d9d1e3; }
.address-heading image { flex: none; width: 24px; height: 24px; }
.contact, .address-actions { display: flex; align-items: baseline; flex-wrap: wrap; gap: 4px 12px; }
.recipient { font-size: 17px; font-weight: 650; }
.phone, .no-address { color: #675f73; font-size: 14px; }
.street { display: block; margin-top: 6px; font-size: 14px; line-height: 1.65; white-space: pre-line; }
.address-options { display: grid; gap: 8px; }
.address-option { display: block; width: 100%; padding: 12px; border: 1px solid #c9c0d4; border-radius: 3px; text-align: left; }
.address-option.selected { border-color: #7046d8; background: #f3edfc; }
.current-label { margin-left: auto; color: #5931a1; font-size: 13px; }
.preferred-label { padding: 1px 6px; border-radius: 3px; background: #eee6fd; color: #59328e; font-size: 12px; }
.address-actions { align-items: center; margin-top: 16px; }
.address-actions button { min-height: 40px; padding: 8px 12px; color: #59328e; font-size: 14px; font-weight: 600; }
.switch { border: 1px solid #a99ab9; border-radius: 3px; }
.add:first-child { padding-left: 0; }
@media (max-width: 560px) {
  .address-panel { padding: 14px; }
  .address-heading { margin-bottom: 14px; padding-bottom: 14px; }
}
</style>
