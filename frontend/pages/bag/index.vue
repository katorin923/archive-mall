<template>
  <view class="market-page">
    <SiteHeader />
    <view class="market-shell sp-shell">
      <view class="crumbs">
        <shop-link url="/pages/index/index" open-type="reLaunch">首页</shop-link>
        <text class="crumb-separator">/</text><text class="crumb-current">购物袋</text>
      </view>
      <view class="page-heading bag-heading">
        <text class="page-title">购物袋</text>
        <view v-if="listState === 'ready' && items.length" class="bag-actions">
          <button v-if="selectedItems.length" class="market-action checkout-button" role="button" tabindex="0"
            :disabled="checkingOut" @click="checkout" @keydown.enter.prevent="checkout" @keydown.space.prevent @keyup.space.prevent="checkout">
            <text class="checkout-amount">{{ selectedTotal == null ? '合计请查看结算报价' : '当前金额 ¥' + selectedTotal }}</text>
            <text>前往结算</text>
          </button>
          <button class="plain-control edit-button" :disabled="checkingOut" @click="toggleEditing">
            {{ editing ? '完成' : '编辑' }}
          </button>
        </view>
      </view>

      <shop-link v-if="hasPending" class="more-link" url="/pages/checkout/index">继续确认上次提交的订单</shop-link>
      <MemberListStatus v-if="listState !== 'ready'" :state="listState" name="购物袋" next="bag" @retry="refreshBag" />
      <view v-else-if="items.length" class="bag-items">
        <view v-for="item in items" :key="item.id" class="bag-row" :class="{ 'bag-row-editing': editing }">
          <shop-link :url="productUrl(item.id)" class="bag-details">
            <image v-if="item.image" :src="item.image" mode="aspectFill" class="bag-photo" />
            <view class="bag-product">
              <text class="bag-name">{{ item.name }}</text>
              <text v-if="item.spec" class="page-caption">{{ item.spec }}</text>
              <text v-if="item.available === false && item.name !== '商品已下架'" class="page-caption">商品已下架</text>
              <text v-if="item.price != null" class="bag-price">¥{{ item.price }}</text>
            </view>
          </shop-link>
          <view class="bag-row-controls">
            <view v-if="editing && item.available !== false" class="quantity-editor">
              <button class="plain-control step-button" :aria-label="'减少' + item.name + '的数量'"
                :disabled="item.quantity <= 1 || item.removing || checkingOut" @click="changeQuantity(item, item.quantity - 1)">−</button>
              <!-- #ifdef H5 -->
              <component :is="'input'" class="quantity-input" type="text" inputmode="numeric" :aria-label="item.name + '的数量'"
                :disabled="item.removing || checkingOut" :value="item.draft ?? String(item.quantity)"
                @input="changeQuantity(item, $event.target.value)" @blur="finishInput(item)" @keyup.enter="$event.target.blur()" />
              <!-- #endif -->
              <!-- #ifndef H5 -->
              <input class="quantity-input" type="number" confirm-type="done" :aria-label="item.name + '的数量'"
                :disabled="item.removing || checkingOut" :value="item.draft ?? String(item.quantity)"
                @input="changeQuantity(item, $event.detail.value)" @blur="finishInput(item)" @confirm="finishInput(item)" />
              <!-- #endif -->
              <button class="plain-control step-button" :aria-label="'增加' + item.name + '的数量'"
                :disabled="item.quantity >= maxQuantity || item.removing || checkingOut" @click="changeQuantity(item, item.quantity + 1)">+</button>
            </view>
            <text v-else class="bag-quantity">数量 × {{ item.quantity }}</text>
            <MarketCheckbox v-model="item.selected" :label="'选择' + item.name" :class="{ 'unavailable-check': item.price == null }"
              :disabled="item.price == null || item.removing || checkingOut" />
          </view>
          <button v-if="editing" class="plain-control remove-button" :aria-label="'删除' + item.name"
            :disabled="item.removing || checkingOut" @click="confirmRemoval(item)">×</button>
        </view>
      </view>
      <view v-else class="empty-bag">
        <image class="bag-drawing" src="/static/market/illustrations/empty-bag.svg" mode="aspectFit" aria-hidden="true" />
        <view class="bag-message">
          <text class="section-name">购物袋还是空的</text>
          <text class="page-caption">去看看游戏、装备与周边，挑选心仪的商品。</text>
          <shop-link class="market-action" url="/pages/category/index">去逛商店</shop-link>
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
    <SiteTabs active="bag" />
  </view>
</template>

<script>
import { computed, ref } from 'vue'
import SiteHeader from '@/components/SiteHeader.vue'
import SiteTabs from '@/components/SiteTabs.vue'
import MarketProduct from '@/components/MarketProduct.vue'
import MarketCheckbox from '@/components/MarketCheckbox.vue'
import MemberListStatus from '@/components/MemberListStatus.vue'
import { products, productUrl, loadProducts } from '@/data/market.js'
import { useShoppingList } from '@/data/shopping.js'
import { LoginRequired, memberRequest, sessionKey, pendingOrderKey } from '@/data/account.js'

const maxQuantity = 2147483647 // mall_bag_item.quantity 的 INT 上限

export default {
  components: { SiteHeader, SiteTabs, MarketProduct, MarketCheckbox, MemberListStatus },
  setup() {
    const { items, listState, loadItems } = useShoppingList('/api/bag')
    const editing = ref(false)
    const checkingOut = ref(false)
    // 仅将勾选且有价格的商品加入账单，单价先折算成整数分再乘件数。
    const selectedItems = computed(() => items.value
      .filter(item => item.selected && item.price != null)
      .map(({ id, name, spec, image, price, quantity }) => ({
        id, name, spec, image, price, quantity, subtotalFen: Math.round(price * 100) * quantity
      })))
    const selectedTotal = computed(() => {
      const totalFen = selectedItems.value.reduce((sum, item) => sum + item.subtotalFen, 0)
      if (!Number.isSafeInteger(totalFen)) return null
      const digits = String(totalFen).padStart(3, '0')
      return digits.slice(0, -2) + '.' + digits.slice(-2)
    })
    // 每个商品对应其最后一个写请求，刷新和结算时可以等待所有商品写完。
    const pending = new Map()

    // 等待已排队的数量修改和删除完成，再从服务端恢复整袋数据。
    async function refreshBag() {
      editing.value = false
      listState.value = 'loading'
      await Promise.all(pending.values())
      await loadItems()
    }

    // 先确认商品 ID 和件数通过预览校验，再通过页面事件传递带展示价格的账单。
    async function checkout() {
      if (checkingOut.value || !selectedItems.value.length) return
      checkingOut.value = true
      try {
        await Promise.all(pending.values())
        if (listState.value !== 'ready' || !selectedItems.value.length) return
        const selection = selectedItems.value.map(({ id, quantity }) => ({ productId: id, quantity }))
        const quote = await memberRequest('/api/checkout/preview', 'POST', selection)
        const { eventChannel } = await uni.navigateTo({ url: '/pages/checkout/index' })
        eventChannel.emit('checkoutBill', quote)
      } catch (error) {
        if (error.statusCode === 409) {
          uni.showToast({ title: '商品已下架，已刷新购物袋', icon: 'none' })
          await refreshBag()
        } else if (error instanceof LoginRequired) await refreshBag()
        else uni.showToast({ title: '结算请求失败，请重试', icon: 'none' })
      } finally {
        checkingOut.value = false
      }
    }

    /**
     * 按操作顺序提交同一商品的写请求，轮到该请求时再次核对登录令牌。
     * @param {object} item 当前购物袋中的商品行
     * @param {string} method PUT 表示设置件数，DELETE 表示移除整行
     * @param {number} [quantity] PUT 时写入的总件数
     */
    function saveItem(item, method, quantity) {
      const token = uni.getStorageSync(sessionKey)
      const path = '/api/bag/' + encodeURIComponent(item.id)
      const previous = pending.get(item.id) || Promise.resolve()
      const request = previous.then(async () => {
        if (uni.getStorageSync(sessionKey) !== token) throw new LoginRequired()
        if (method === 'PUT') {
          await memberRequest(path + '?quantity=' + quantity, 'PUT')
        } else {
          await memberRequest(path, 'DELETE')
          items.value = items.value.filter(row => row !== item)
          if (!items.value.length) editing.value = false
        }
      }).catch(error => {
        if (listState.value !== 'ready') return
        if (!(error instanceof LoginRequired)) {
          uni.showToast({ title: method === 'PUT' ? '数量保存失败，正在刷新' : '删除失败，正在刷新', icon: 'none' })
        }
        refreshBag()
      }).finally(() => {
        if (pending.get(item.id) === request) pending.delete(item.id)
      })
      pending.set(item.id, request)
    }

    /**
     * 先保留输入草稿，只有合法且发生变化的件数才排队保存。
     * @param {object} item 正在编辑的商品行
     * @param {string|number} value 输入框或加减按钮给出的目标件数
     */
    function changeQuantity(item, value) {
      if (item.removing) return
      item.draft = String(value)
      const quantity = Number(value)
      if (!/^\d+$/.test(item.draft) || quantity < 1 || quantity > maxQuantity || quantity === item.quantity) return
      item.quantity = quantity
      saveItem(item, 'PUT', quantity)
    }

    /**
     * 结束编辑时清除临时输入，使界面重新显示最近一次接受的有效件数。
     * @param {object} item 要结束编辑的商品行
     */
    function finishInput(item) {
      if (item.draft == null) return
      if (!/^\d+$/.test(item.draft) || Number(item.draft) !== item.quantity) {
        uni.showToast({ title: '请输入 1 至 2147483647 的整数', icon: 'none' })
      }
      item.draft = undefined
    }

    // 离开编辑模式前处理每行未完成的输入。
    function toggleEditing() {
      if (editing.value) items.value.forEach(finishInput)
      editing.value = !editing.value
    }

    /**
     * 在用户确认且商品仍在列表中时，将删除操作接在已有写请求之后。
     * @param {object} item 要从购物袋移除的商品行
     */
    function confirmRemoval(item) {
      if (item.removing) return
      item.removing = true
      uni.showModal({
        title: '删除商品',
        content: '确定从购物袋中删除“' + item.name + '”吗？',
        cancelText: '取消',
        confirmText: '删除',
        confirmColor: '#b52d41',
        success: result => {
          if (result.confirm && items.value.includes(item)) saveItem(item, 'DELETE')
          else item.removing = false
        },
        fail: () => { item.removing = false }
      })
    }

    return {
      items, listState, editing, maxQuantity, refreshBag, toggleEditing, changeQuantity, finishInput, confirmRemoval,
      selectedItems, selectedTotal, checkingOut, checkout
    }
  },
  data: () => ({ hasPending: false }),
  computed: { picks() { return products.value.slice(0, 4) } },
  onShow() {
    const pending = uni.getStorageSync(pendingOrderKey)
    this.hasPending = !!pending && pending.owner === uni.getStorageSync(sessionKey)
    this.refreshBag()
    loadProducts()
  },
  methods: { productUrl }
}
</script>

<style scoped>
@import '../../styles/market-interior.css';
.bag-heading { display: flex; flex-wrap: wrap; align-items: center; justify-content: space-between; gap: 12px; }
.bag-actions { display: flex; align-items: center; gap: 12px; max-width: 100%; margin-left: auto; }
.checkout-button { display: inline-grid; grid-template-columns: minmax(0, auto) auto; gap: 12px; min-width: 0; padding: 8px 16px; }
.checkout-button[disabled] { opacity: .7; }
.checkout-amount { padding-right: 12px; border-right: 1px solid #ffffff80; white-space: normal; font-variant-numeric: tabular-nums; overflow-wrap: anywhere; }
.edit-button { flex: none; padding: 7px 16px; border: 1px solid #6945a3; border-radius: 4px; background: #fff; color: #59328e; font-weight: 600; }
.bag-items { overflow: hidden; border: 2px solid #383049; border-radius: 4px; background: #fff; }
.bag-row {
  position: relative; isolation: isolate; overflow: hidden;
  display: grid; grid-template-columns: minmax(0, 1fr) auto; align-items: center;
  gap: 16px; padding: 0 12px 0 16px;
}
.bag-row-editing { grid-template-columns: minmax(0, 1fr) auto auto; }
/* 以数量所在列为起点，让像素只在控件左侧过渡。 */
.bag-row::before {
  content: ''; position: absolute; grid-column: 2 / auto; inset: 0 0 0 -84px;
  z-index: -1; pointer-events: none;
  background: #eee6fd url('/static/market/illustrations/bag-pixel-edge.svg') left top / 168px 120px repeat-y;
}
.bag-details { display: flex; align-items: center; gap: 16px; min-width: 0; padding: 16px 0; }
.bag-row + .bag-row { border-top: 1px solid #dfd8e7; }
.bag-photo { width: 72px; height: 72px; flex-shrink: 0; border-radius: 3px; }
.bag-product { flex: 1; min-width: 0; }
.bag-name { font-weight: 650; overflow-wrap: anywhere; }
.bag-product .page-caption { margin: 3px 0; }
.bag-price { display: block; color: #6945a3; }
.bag-row-controls { display: flex; flex: none; align-items: center; gap: 4px; }
.bag-quantity { white-space: nowrap; font-size: 14px; }
.unavailable-check { opacity: .4; }
.quantity-editor { display: flex; flex: none; align-items: center; border: 1px solid #b7acc7; border-radius: 4px; background: #fff; }
.step-button, .remove-button { display: flex; align-items: center; justify-content: center; width: 36px; height: 36px; font-size: 22px; }
.step-button { color: #59328e; }
.step-button[disabled], .remove-button[disabled] { opacity: .45; }
.quantity-input { width: 64px; height: 36px; padding: 0 3px; border: 0; border-inline: 1px solid #dfd8e7; border-radius: 0; background: #fff; color: inherit; text-align: center; font-size: 16px; }
.remove-button { flex: none; border-radius: 4px; background: #fff0f1; color: #b52d41; }
.empty-bag {
  display: flex; align-items: center; justify-content: center; gap: 45px; box-sizing: border-box;
  min-height: 250px; padding: 32px; border: 2px solid #29263d; border-radius: 4px;
  box-shadow: 4px 4px 0 #29263d; background: #eae2fc;
}
.bag-message .market-action { margin-top: 21px; }
.bag-drawing { display: block; flex-shrink: 0; width: 154px; height: 140px; image-rendering: pixelated; }
@media (max-width: 720px) {
  .empty-bag { flex-direction: column; gap: 14px; min-height: 0; padding: 26px 16px; text-align: center; }
  .bag-drawing { width: 121px; height: 110px; }
  .bag-message .market-action { margin-top: 16px; }
}
@media (max-width: 560px) {
  .bag-actions { gap: 8px; }
  .checkout-button { gap: 2px 8px; padding: 7px 10px; }
  .checkout-amount { padding-right: 8px; }
  .edit-button { padding-inline: 12px; }
  .bag-row { gap: 8px; padding: 0 4px 0 12px; }
  .bag-row::before { left: -48px; background-size: 112px 80px; }
  .bag-details { gap: 10px; }
  .bag-photo { width: 52px; height: 52px; }
  .bag-row-editing { grid-template-columns: minmax(0, 1fr) auto 36px; padding: 12px; }
  .bag-row-editing .bag-details { grid-column: 1 / 3; grid-row: 1; padding: 0; }
  .bag-row-editing .bag-row-controls { grid-column: 2 / -1; grid-row: 2; justify-self: end; }
  .bag-row-editing .remove-button { grid-column: 3; grid-row: 1; }
}
</style>
