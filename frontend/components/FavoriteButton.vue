<template>
  <button :class="compact ? 'save-button' : 'favorite'" :aria-label="label + productName"
    :disabled="busy" @click="change">
    <image :src="'/static/market/icons/' + (active ? 'heart-active' : 'heart') + '.svg'" mode="aspectFit" />
    <text v-if="!compact">{{ active ? '取消收藏' : '收藏' }}</text>
  </button>
</template>

<script>
import { shoppingAction } from '@/data/shopping.js'

export default {
  props: { productId: String, productName: String, saved: Boolean, compact: Boolean },
  emits: ['removed'],
  // saved 由收藏列表传入，confirmed 记录本页面收到服务端确认后的变更。
  data() { return { confirmed: false, busy: false } },
  computed: {
    active() { return this.saved || this.confirmed },
    label() { return this.active ? '取消收藏' : '收藏' }
  },
  mounted() {
    // 同一商品可能同时出现在详情和推荐卡片中，各按钮通过事件共享操作结果。
    uni.$on('favorite-changed', this.update)
    uni.$on('session-changed', this.reset)
  },
  beforeUnmount() {
    uni.$off('favorite-changed', this.update)
    uni.$off('session-changed', this.reset)
  },
  methods: {
    // 账号切换后清除上一个账号留下的本地确认状态。
    reset() { this.confirmed = false },
    /**
     * 同步同一商品在其他按钮上完成的操作，必要时通知收藏列表移除卡片。
     * @param {string} id 发生变更的商品 ID
     * @param {boolean} saved 服务端确认的收藏状态
     */
    update(id, saved) {
      if (this.productId !== id) return
      this.confirmed = saved
      if (this.saved && !saved) this.$emit('removed', id)
    },
    // 等待收藏请求成功再广播状态，同一次操作期间屏蔽重复点击。
    async change() {
      if (this.busy) return
      this.busy = true
      const save = !this.active
      try {
        const done = await shoppingAction('/api/favorites/' + encodeURIComponent(this.productId), save ? 'PUT' : 'DELETE')
        if (done) {
          uni.$emit('favorite-changed', this.productId, save)
          uni.showToast({ title: save ? '已收藏' : '已取消收藏', icon: 'none' })
        }
      } catch {
        uni.showToast({ title: '收藏操作失败，请重试', icon: 'none' })
      } finally {
        this.busy = false
      }
    }
  }
}
</script>

<style scoped>
.save-button { position: absolute; top: 9px; right: 9px; display: flex; align-items: center; justify-content: center; width: 31px; height: 31px; padding: 0; border: 1px solid #c2b8ca; border-radius: 3px; background: #fffffff0; }
.save-button image { width: 16px; height: 16px; }
.favorite { display: flex; justify-content: center; align-items: center; gap: 8px; min-height: 46px; margin: 0; padding: 0 18px; border: 2px solid #29263d; border-radius: 4px; background: #fff; color: #3f3350; font-size: 14px; }
.favorite image { width: 18px; height: 18px; }
@media (hover:hover) { .save-button:hover { background: #f4eafe; } }
@media (max-width: 650px) {
  .save-button { top: 6px; right: 6px; width: 27px; height: 27px; }
  .save-button image { width: 14px; height: 14px; }
}
</style>
