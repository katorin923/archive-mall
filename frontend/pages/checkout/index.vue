<template>
  <view class="market-page">
    <SiteHeader />
    <view class="market-shell sp-shell">
      <view class="crumbs">
        <shop-link url="/pages/bag/index" open-type="reLaunch">购物袋</shop-link>
        <text class="crumb-separator">/</text><text class="crumb-current">结算账单</text>
      </view>
      <view class="page-heading"><text class="page-title">结算账单</text></view>

      <view v-if="pending" class="bill empty-bill" aria-live="polite">
        <text class="section-name">{{ pending.orderNo ? '订单已创建' : '正在确认上次提交的订单' }}</text>
        <text>应付金额 ¥{{ money(pending.bill.total) }}</text>
        <text v-if="message" class="notice">{{ message }}</text>
        <button class="market-action" :disabled="busy" @click="submit">{{ busy ? '正在确认…' : pending.orderNo ? '查看订单' : '继续确认上次提交' }}</button>
      </view>
      <view v-else :class="{ 'checkout-layout': bill }">
        <view v-if="bill" class="address-column">
          <CheckoutAddress ref="addressPanel" v-model="address" />
        </view>
        <view v-if="bill" class="bill">
          <view class="bill-heading">
            <text class="section-name">商品明细</text><text>小计</text>
          </view>
          <view v-for="item in bill.items" :key="item.productId" class="bill-row">
            <view class="bill-product">
              <image v-if="item.image" class="product-photo" :src="productImageUrl(item.image)" mode="aspectFill" aria-hidden="true" />
              <view class="product-info">
                <text class="product-name">{{ item.name }}</text>
                <text v-if="item.spec" class="product-spec">{{ item.spec }}</text>
                <text v-if="item.problem" class="issue">{{ item.problem }} · 可售 {{ item.available }} 件</text>
                <text class="unit-price">¥{{ money(item.unitPrice) }} × {{ item.quantity }}</text>
              </view>
            </view>
            <text class="subtotal">¥{{ money(item.subtotal) }}</text>
          </view>
          <view class="bill-footer">
            <view class="bill-total"><text>运费 ¥{{ money(bill.freight) }}</text><text>应付金额</text><text class="amount">¥{{ money(bill.total) }}</text></view>
            <button class="market-action pay-button" :disabled="!canSubmit" @click="submit">{{ busy ? '正在提交…' : bill.orderingEnabled ? '提交订单' : '下单暂未开放' }}</button>
            <text v-if="message" class="notice" role="status">{{ message }}</text>
          </view>
        </view>
        <view v-else class="bill empty-bill">
          <text>请先在购物袋中勾选要结算的商品。</text>
          <shop-link class="market-action" url="/pages/bag/index" open-type="reLaunch">返回购物袋</shop-link>
        </view>
      </view>
    </view>
    <SiteTabs active="bag" />
  </view>
</template>

<script>
import SiteHeader from '@/components/SiteHeader.vue'
import SiteTabs from '@/components/SiteTabs.vue'
import CheckoutAddress from '@/components/CheckoutAddress.vue'
import { memberRequest, sessionKey, pendingOrderKey } from '@/data/account.js'
import { orderUrl, money } from '@/data/orders.js'
import { productImageUrl } from '@/data/api.js'

export default {
  components: { SiteHeader, SiteTabs, CheckoutAddress },
  data() { return { bill: null, address: null, pending: null, busy: false, message: '', owner: '' } },
  computed: {
    canSubmit() { return this.bill?.orderingEnabled && !this.bill.shortages.length && this.address?.id && !this.busy }
  },
  onLoad() {
    this.owner = uni.getStorageSync(sessionKey)
    this.pending = this.savedSubmission()
    this.getOpenerEventChannel()?.once?.('checkoutBill', bill => { this.bill = bill })
  },
  onShow() {
    if (this.owner !== uni.getStorageSync(sessionKey)) {
      this.bill = null
      this.pending = null
    }
    this.$refs.addressPanel?.refresh()
  },
  methods: {
    productImageUrl, money,
    savedSubmission() {
      const saved = uni.getStorageSync(pendingOrderKey)
      return saved && saved.owner === this.owner ? saved : null
    },
    clearSubmission(id) {
      if (this.savedSubmission()?.request.requestId === id) uni.removeStorageSync(pendingOrderKey)
      this.pending = null
    },
    async submit() {
      if (this.busy || this.owner !== uni.getStorageSync(sessionKey)) return
      const prior = this.savedSubmission()
      if (prior && !this.pending) {
        this.pending = prior
        return
      }
      if (!this.pending && !this.canSubmit) return
      this.busy = true
      this.message = ''
      const submission = this.pending || {
        owner: this.owner, bill: this.bill, request: {
          requestId: Date.now().toString(36) + '-' + Math.random().toString(36).slice(2) + Math.random().toString(36).slice(2),
          addressId: this.address.id, quoteId: this.bill.quoteId,
          items: this.bill.items.map(({ productId, quantity }) => ({ productId, quantity }))
        }
      }
      const id = submission.request.requestId
      try {
        // 先持久化买家已确认的请求。断网、刷新和重新选地址均不能改变重试的内容。
        uni.setStorageSync(pendingOrderKey, submission)
        this.pending = submission
        if (!submission.orderNo) {
          const created = await memberRequest('/api/orders', 'POST', submission.request)
          submission.orderNo = created.orderNo
          uni.setStorageSync(pendingOrderKey, submission)
        }
        await uni.redirectTo({ url: orderUrl(submission.orderNo) })
        this.clearSubmission(id)
      } catch (error) {
        if (this.owner !== uni.getStorageSync(sessionKey)) {
          this.pending = null
          this.bill = null
          return
        }
        if (error.statusCode === 409 && error.data?.quoteId) {
          this.clearSubmission(id)
          this.bill = error.data
          this.message = this.bill.shortages.length ? '商品数量已变化，请返回购物袋调整' : '价格已更新，请核对后再次提交'
        } else if ([400, 403].includes(error.statusCode)) {
          this.clearSubmission(id)
          this.bill = submission.bill
          this.message = error.statusCode === 400 ? '请重新选择收货地址' : '当前账号无法下单'
        } else {
          this.message = error.statusCode === 503 ? '下单暂不可用，请稍后确认' : '订单结果尚未确认，可安全重试'
        }
      } finally { this.busy = false }
    }
  }
}
</script>

<style scoped>
@import '../../styles/market-interior.css';
.checkout-layout { display: grid; grid-template-columns: minmax(0, 2.15fr) minmax(300px, 1fr); grid-template-areas: 'bill address'; align-items: start; gap: 24px; }
.address-column { grid-area: address; min-width: 0; }
.bill { grid-area: bill; min-width: 0; max-width: 860px; border: 2px solid #383049; border-radius: 4px; background: #fff; font-variant-numeric: tabular-nums; }
.bill-heading, .bill-row, .bill-footer { display: flex; align-items: center; justify-content: space-between; gap: 16px; }
.bill-heading, .bill-row { margin: 0 24px; padding: 18px 0; }
.bill-heading { border-bottom: 1px solid #d9d1e3; color: #675f73; font-size: 14px; }
.bill-heading .section-name { color: #29263d; }
.bill-row + .bill-row { border-top: 1px solid #e5e0eb; }
.bill-product { display: flex; align-items: center; gap: 14px; min-width: 0; }
.product-photo { width: 60px; height: 60px; flex: none; border-radius: 3px; }
.product-info { display: grid; gap: 4px; min-width: 0; overflow-wrap: anywhere; }
.product-name, .subtotal { font-weight: 650; }
.product-spec, .unit-price { color: #675f73; font-size: 14px; }
.subtotal { text-align: right; }
.bill-footer { flex-wrap: wrap; padding: 20px 24px; border-top: 2px dashed #c5b6d7; background: #f3edfc; }
.bill-total { display: flex; flex-wrap: wrap; align-items: baseline; gap: 10px; }
.amount { color: #5931b1; font-size: 26px; font-weight: 700; overflow-wrap: anywhere; }
.pay-button { min-width: 112px; }
.issue, .notice { color: #923a25; font-size: 14px; }
.notice { width: 100%; }
.empty-bill { display: flex; align-items: center; flex-direction: column; gap: 18px; padding: 40px 16px; text-align: center; }
@media (max-width: 860px) {
  .checkout-layout { grid-template-columns: minmax(0, 1fr); grid-template-areas: 'address' 'bill'; gap: 16px; }
}
@media (max-width: 560px) {
  .bill-heading, .bill-row { margin: 0 14px; padding: 14px 0; }
  .bill-row, .bill-product { gap: 10px; }
  .product-photo { width: 44px; height: 44px; }
  .bill-footer { padding: 16px 14px; }
  .pay-button { flex: auto; }
}
</style>
