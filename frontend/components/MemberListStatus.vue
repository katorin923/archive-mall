<template>
  <view class="list-status" aria-live="polite">
    <text v-if="state === 'loading'">正在加载{{ name }}…</text>
    <template v-else-if="state === 'guest'">
      <text>登录后查看{{ name }}</text>
      <shop-link class="market-action" :url="'/pages/login/index?next=' + next">登录 / 注册</shop-link>
    </template>
    <template v-else>
      <text>{{ name }}加载失败</text>
      <button class="market-action" @click="$emit('retry')">重新加载</button>
    </template>
  </view>
</template>

<script>
// 会员列表共用此状态栏。next 指定登录后的去向，加载失败时由父组件处理 retry。
export default { props: { state: String, name: String, next: String }, emits: ['retry'] }
</script>

<style scoped>
@import '../styles/market-interior.css';
.list-status { display: flex; flex-direction: column; align-items: center; justify-content: center; gap: 16px; min-height: 180px; border: 2px solid #383049; border-radius: 4px; background: #fff; }
</style>
