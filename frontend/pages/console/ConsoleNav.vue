<template>
  <view class="console-nav">
    <view class="tabs" aria-label="控制台导航">
      <button v-for="tab in tabs" :key="tab.key" :class="{ current: active === tab.key }"
        role="button" tabindex="0" :aria-pressed="tab.key === active" @click="$emit('select', tab.key)">{{ tab.label }}</button>
    </view>
    <slot />
  </view>
</template>

<script>
export default {
  props: { active: { type: String, required: true }, admin: Boolean },
  emits: ['select'],
  computed: {
    tabs() {
      const tabs = [{ key: 'products', label: '商品管理' }, { key: 'trash', label: '回收站' }]
      if (this.admin) tabs.push({ key: 'orders', label: '订单管理' }, { key: 'staff', label: '补货员账号' })
      return tabs
    }
  }
}
</script>

<style scoped>
.console-nav, .tabs { display: flex; align-items: center; flex-wrap: wrap; gap: 8px; }
.console-nav { justify-content: space-between; gap: 12px; margin-bottom: 24px; }
.tabs button { width: auto; margin: 0; padding: 8px 16px; border: 1.5px solid #50445d; border-radius: 4px; box-shadow: 2px 2px 0 #d6cfe0; background: #fff; color: #40344e; font: 700 17px/1.4 SavePixel, sans-serif; }
.tabs .current { background: #383049; color: #fff; }
@media (max-width: 650px) {
  .console-nav { margin-bottom: 18px; }
  .tabs { gap: 5px; }
  .tabs button { padding: 7px 9px; font-size: 13px; }
}
</style>
