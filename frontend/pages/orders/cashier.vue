<template>
  <web-view v-if="url" :src="url" />
  <view v-else class="market-shell"><text>请从订单详情进入收银台</text></view>
</template>
<script>
export default {
  data: () => ({ url: '' }),
  onLoad() {
    this.getOpenerEventChannel()?.once?.('openCashier', url => { this.url = url })
  }
}
</script>
