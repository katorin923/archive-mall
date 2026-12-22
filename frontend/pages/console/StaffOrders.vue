<template>
  <view class="sheet">
    <text class="section-name">订单管理</text>
    <view class="filters">
      <input v-model.trim="search" placeholder="输入完整订单号" @confirm="open(search)" />
      <button :disabled="busy || !search" @click="open(search)">查询</button>
      <button :disabled="busy" @click="list(1)">全部订单</button>
      <button :disabled="busy" @click="audit">交易监控与库存对账</button>
    </view>
    <text v-if="message" class="notice" role="status">{{ message }}</text>
    <view v-if="metrics" class="order-sheet">
      <text class="section-name">交易监控</text>
      <view class="order-row">最老未发送事件等待 {{ metrics.oldestUnsentSeconds }} 秒</view>
      <view class="order-row">到期未处理 {{ metrics.expiredPendingOrders }} 单</view>
      <view class="order-row">长时间关单中 {{ metrics.overdueClosingOrders }} 单</view>
      <view class="order-row">失败队列 {{ metrics.failedQueueMessages == null ? '暂时无法读取' : metrics.failedQueueMessages + ' 条' }}</view>
      <text class="section-name">库存对账</text>
      <text v-if="!differences.length" class="reference">订单明细、锁定库存与流水一致</text>
      <view v-for="sku in differences" :key="sku.productId" class="order-row">
        <view><text>{{ sku.productId }} · 已锁 {{ sku.locked }} / 应锁 {{ sku.expected }}</text>
          <button v-for="row in sku.orders" :key="row.orderNo" class="browse-order" @click="open(row.orderNo)">
            {{ row.orderNo }} · 应锁 {{ row.expectedLocked }} / 流水 {{ row.flowLocked }}
          </button>
        </view>
      </view>
    </view>
    <template v-else-if="detail">
      <text class="state">{{ orderStates[detail.order.status] }}</text>
      <text class="reference">{{ detail.order.orderNo }} · ¥{{ money(detail.order.total) }}</text>
      <view v-for="line in detail.items" :key="line.productId" class="order-row">{{ line.name }} × {{ line.quantity }}</view>
      <text class="reference">{{ detail.address.recipient }} · {{ detail.address.phone }} · {{ detail.address.region }} {{ detail.address.detail }}</text>
      <text v-if="detail.trackingNo" class="reference">{{ detail.carrier }} · {{ detail.trackingNo }}</text>
      <text v-if="detail.payment" class="reference">商户支付单 {{ detail.payment.merchantNo }} · {{ detail.payment.channel }} {{ detail.payment.channelNo || '' }}</text>
      <text v-if="detail.paymentStatus === 'LATE'" class="notice">异常收款已登记</text>
      <text v-if="detail.refund" class="reference">{{ detail.refund.status === 'SUCCEEDED' ? '已退款' : '正在退款' }} ¥{{ money(detail.refund.amount) }} · 退款单 {{ detail.refund.refundNo }} {{ detail.refund.channelRefundNo || '' }}</text>
      <view v-if="detail.order.status === 'PENDING_SHIPMENT'" class="filters">
        <input v-model.trim="carrier" placeholder="物流公司" maxlength="80" /><input v-model.trim="trackingNo" placeholder="物流单号" maxlength="120" />
        <button :disabled="busy || !carrier || !trackingNo" @click="action('ship')">登记发货</button>
      </view>
      <view class="actions">
        <button v-if="['PENDING_PAYMENT','PENDING_SHIPMENT','PENDING_RECEIPT','COMPLETED'].includes(detail.order.status)" :disabled="busy" @click="action('cancel')">取消订单</button>
        <button v-if="detail.order.status === 'AWAITING_RETURN'" :disabled="busy" @click="action('accept-return')">确认退回并验收入库</button>
        <button :disabled="busy" @click="open(detail.order.orderNo)">刷新</button>
      </view>
      <view v-if="detail.stockFlows.length" class="flow-list">
        <text class="section-name">库存流水</text>
        <view v-for="flow in detail.stockFlows" :key="flow.action + flow.productId" class="order-row">
          <text>{{ actions[flow.action] }} {{ flow.quantity }} 件 · {{ formatTime(flow.createdAt) }}</text><text class="reference">SKU {{ flow.productId }}</text>
        </view>
      </view>
    </template>
    <template v-else>
      <text v-if="loading">正在读取订单…</text><text v-else-if="!orders.length && !message">暂无订单</text>
      <button v-for="order in orders" :key="order.orderNo" class="browse-order" :disabled="busy" @click="open(order.orderNo)">
        <text>{{ orderStates[order.status] }} · ¥{{ money(order.total) }}</text><text class="reference">{{ order.orderNo }}</text>
      </button>
      <view v-if="page > 1 || orders.length === 20" class="filters">
        <button :disabled="page <= 1 || busy" @click="list(page-1)">上一页</button>
        <button :disabled="orders.length < 20 || busy" @click="list(page+1)">下一页</button>
      </view>
    </template>
  </view>
</template>
<script>
import { orderStates, money } from '@/data/orders.js'
import { consoleRequest, confirmAction, formatTime, panelRequests } from './requests.js'
export default {
  mixins: [panelRequests],
  data: () => ({ orderStates, actions: { LOCK: '锁定', RELEASE: '释放', SHIP: '发货', RETURN: '退回入库' }, orders: [], detail: null, metrics: null, differences: [], search: '', page: 1, carrier: '', trackingNo: '' }),
  mounted() { this.list(1) },
  methods: {
    money, formatTime,
    audit() {
      return this.run(async () => {
        const [metrics, differences] = await Promise.all([consoleRequest('/orders/monitor'), consoleRequest('/orders/reconciliation')])
        this.metrics = metrics
        this.differences = differences
      })
    },
    list(page) {
      return this.run(async () => {
        this.detail = null
        this.metrics = null
        this.orders = await consoleRequest('/orders?page=' + page)
        this.page = page
        this.loading = false
      })
    },
    open(number) {
      if (!number) return
      return this.run(async () => {
        this.detail = await consoleRequest('/orders/' + encodeURIComponent(number))
        this.metrics = null
        this.trackingNo = ''
        this.carrier = ''
      })
    },
    async action(action) {
      const orderNo = this.detail.order.orderNo
      if (!await confirmAction('确认操作', { ship: '确认已交付物流并扣减实物库存？', cancel: '确认取消此订单？', 'accept-return': '确认退回商品已验收，登记入库并退款？' }[action])) return
      await this.run(async () => {
        const path = '/orders/' + encodeURIComponent(orderNo)
        await consoleRequest(path + '/' + action, 'POST', action === 'ship' ? { carrier: this.carrier, trackingNo: this.trackingNo } : undefined)
        this.detail = await consoleRequest(path)
      })
    }
  }
}
</script>
<style scoped>
@import '../../styles/market-interior.css';
@import './console.css';
@import '../orders/orders.css';
.filters input { min-width: 170px; padding: 6px 12px; border: 1px solid #a69bb3; border-radius: 3px; }
.browse-order { display: block; width: 100%; margin: 0; padding: 12px 0; text-align: left; border-bottom: 1px solid #ded7e7; background: white; font-size: 16px; line-height: 1.5; }
.flow-list { margin-top: 24px; }
</style>
