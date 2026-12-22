<template>
  <view class="market-page">
    <SiteHeader />
    <view class="market-shell sp-shell">
      <view class="crumbs"><shop-link url="/pages/orders/index">我的订单</shop-link><text>/</text><text>订单详情</text></view>
      <view class="page-heading"><text class="page-title">订单详情</text></view>
      <MemberListStatus v-if="!detail" :state="state" name="订单" next="orders" @retry="refresh" />
      <view v-else class="order-sheet">
        <text class="state">{{ orderStates[status] }}</text>
        <text class="reference">订单号 {{ number }}</text>
        <text v-if="status === 'PENDING_PAYMENT'" class="reference">{{ remaining ? '剩余付款时间 ' + countdown : '付款时间已截止' }}</text>
        <text v-if="status === 'PENDING_PAYMENT' && detail.paymentStatus === 'REQUESTED'" class="reference">支付结果确认中</text>
        <view v-for="line in detail.items" :key="line.productId" class="order-row">
          <text>{{ line.name }} × {{ line.quantity }}</text><text>单价 ¥{{ money(line.unitPrice) }}</text>
        </view>
        <view class="total"><text>运费 ¥{{ money(detail.freight) }}</text><text class="price">应付 ¥{{ money(detail.order.total) }}</text></view>
        <view class="order-row"><view><text>{{ detail.address.recipient }} · {{ detail.address.phone }}</text>
          <text class="reference">{{ detail.address.region }} {{ detail.address.detail }}</text></view></view>
        <text v-if="detail.trackingNo" class="reference">{{ detail.carrier }} · {{ detail.trackingNo }}</text>
        <text v-if="detail.refund" class="reference">{{ detail.refund.status === 'SUCCEEDED' ? '已退款' : '正在退款' }} ¥{{ money(detail.refund.amount) }} · 退款单 {{ detail.refund.refundNo }}</text>
        <view class="actions">
          <button v-if="status === 'PENDING_PAYMENT'" class="primary" :disabled="busy || !remaining" @click="act('pay')">继续付款</button>
          <button v-if="['PENDING_PAYMENT','PENDING_SHIPMENT','PENDING_RECEIPT','COMPLETED'].includes(status)" :disabled="busy" @click="cancel">
            {{ status === 'PENDING_PAYMENT' ? '取消订单' : status === 'PENDING_SHIPMENT' ? '申请退款' : '申请退货退款' }}
          </button>
          <button v-if="status === 'PENDING_RECEIPT'" :disabled="busy" @click="receive">确认收货</button>
          <button :disabled="busy" @click="refresh">刷新状态</button>
        </view>
        <text v-if="message" class="reference" role="status">{{ message }}</text>
      </view>
    </view>
  </view>
</template>
<script>
import SiteHeader from '@/components/SiteHeader.vue'
import MemberListStatus from '@/components/MemberListStatus.vue'
import { memberRequest, LoginRequired } from '@/data/account.js'
import { orderStates, money } from '@/data/orders.js'

function confirm(title, content) {
  return new Promise(resolve => uni.showModal({ title, content, success: res => resolve(res.confirm), fail: () => resolve(false) }))
}

export default {
  components: { SiteHeader, MemberListStatus },
  data: () => ({ orderStates, number: '', detail: null, state: 'loading', busy: false, timer: null, remaining: 0, clockOffset: 0, message: '' }),
  computed: {
    status() { return this.detail?.order.status },
    countdown() { return Math.floor(this.remaining / 60) + ':' + String(this.remaining % 60).padStart(2, '0') }
  },
  onLoad(query) { this.number = query.orderNo || '' },
  // #ifdef H5
  mounted() {
    window.addEventListener('pageshow', this.returnFromCashier)
    document.addEventListener('visibilitychange', this.returnFromCashier)
  },
  beforeUnmount() {
    window.removeEventListener('pageshow', this.returnFromCashier)
    document.removeEventListener('visibilitychange', this.returnFromCashier)
  },
  // #endif
  onShow() {
    this.detail = null
    this.refresh()
    this.timer = setInterval(() => this.tick(true), 1000)
  },
  onHide() { clearInterval(this.timer) },
  onUnload() { clearInterval(this.timer) },
  methods: {
    money,
    // #ifdef H5
    returnFromCashier() {
      if (document.visibilityState === 'visible' && this.status === 'PENDING_PAYMENT') this.refresh()
    },
    // #endif
    async openCashier(url) {
      if (!/^https:\/\/[^/\s]+(?:[/?#]|$)/i.test(url)) throw new Error('收银台地址无效')
      // #ifdef H5
      window.location.assign(url)
      // #endif
      // #ifndef H5
      const { eventChannel } = await uni.navigateTo({ url: '/pages/orders/cashier' })
      eventChannel.emit('openCashier', url)
      // #endif
    },
    path() { return '/api/orders/' + encodeURIComponent(this.number) },
    tick(refreshAtExpiry) {
      if (!this.detail) return
      const previous = this.remaining
      this.remaining = Math.max(0, Math.ceil((Date.parse(this.detail.order.expiresAt) - Date.now() - this.clockOffset) / 1000))
      if (refreshAtExpiry && previous && !this.remaining && this.status === 'PENDING_PAYMENT') this.refresh()
    },
    async read() {
      this.detail = await memberRequest(this.path(), 'GET')
      this.clockOffset = Date.parse(this.detail.serverTime) - Date.now()
      this.tick(false)
      this.state = 'ready'
    },
    async refresh() {
      if (this.busy || !this.number) { if (!this.number) this.state = 'error'; return }
      this.busy = true
      try {
        await this.read()
        if (['CLOSING','REFUNDING'].includes(this.status) ||
            this.status === 'PENDING_PAYMENT' && (this.detail.paymentStatus === 'REQUESTED' || !this.remaining)) {
          await memberRequest(this.path() + '/refresh', 'POST')
          await this.read()
        }
        this.message = ''
      } catch (e) {
        if (e instanceof LoginRequired) this.detail = null
        this.state = e instanceof LoginRequired ? 'guest' : 'error'
        this.message = '状态刷新失败，请重试'
      } finally { this.busy = false }
    },
    async cancel() {
      if (await confirm('取消订单', ['PENDING_RECEIPT','COMPLETED'].includes(this.status) ? '商品退回并验收后处理退款。确认申请？' : '确认取消这笔订单？')) await this.act('cancel')
    },
    async receive() {
      if (await confirm('确认收货', '请确认已收到此订单中的全部商品。')) await this.act('receive')
    },
    async act(action) {
      if (this.busy || (action === 'pay' && !this.remaining)) return
      this.busy = true
      this.message = ''
      try {
        const result = await memberRequest(this.path() + '/' + action, 'POST')
        if (action === 'pay' && result.checkoutUrl && result.status === 'PENDING_PAYMENT') {
          await this.openCashier(result.checkoutUrl)
          return
        }
        if (action === 'pay' && result.channel === 'test' && result.status === 'PENDING_PAYMENT') {
          if (await confirm('测试收银台', '确认模拟支付 ¥' + money(this.detail.order.total) + '？')) {
            await memberRequest(this.path() + '/test-pay', 'POST')
          }
        }
        await memberRequest(this.path() + '/refresh', 'POST')
        await this.read()
      } catch (e) {
        this.message = e.statusCode === 503 ? '支付渠道暂不可用，请稍后重试' : '操作结果未确认，请刷新订单'
        try { await this.read() } catch { this.detail = null; this.state = 'error' }
      } finally { this.busy = false }
    }
  }
}
</script>
<style scoped>
@import '../../styles/market-interior.css';
@import './orders.css';
</style>
