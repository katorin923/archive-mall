<template>
  <view class="item-card">
    <view class="image-panel">
      <shop-link :url="url" class="photo-link" :aria-label="'查看' + product.name"><image class="photo" :src="product.image" mode="aspectFill" :alt="product.name" lazy-load /></shop-link>
      <text v-if="product.tag" class="item-tag" :class="{ fresh: product.tag === '新品', hit: product.tag === '人气' }">{{ product.tag }}</text>
      <FavoriteButton :product-id="product.id" :product-name="product.name" :saved="saved" compact @removed="$emit('removed', $event)" />
    </view>
    <shop-link :url="url" class="details-link">
      <view class="info">
        <text class="product-name">{{ product.name }}</text>
        <text class="spec">{{ product.spec }}</text>
        <view class="price-row"><text v-if="product.available === false" class="spec">商品已下架</text><text v-else class="price"><text class="yen">¥</text>{{ product.price }}</text><image class="more" src="/static/market/icons/arrow.svg" mode="aspectFit" /></view>
      </view>
    </shop-link>
  </view>
</template>

<script>
import FavoriteButton from './FavoriteButton.vue'
import { productUrl } from '@/data/market.js'
// 图片和商品信息共用详情链接，收藏按钮独立操作，并把取消收藏事件传回列表。
export default {
  components: { FavoriteButton },
  props: { product: { type: Object, required: true }, saved: Boolean },
  emits: ['removed'],
  computed: { url() { return productUrl(this.product.id) } }
}
</script>

<style scoped>
.item-card { min-width: 0; overflow: hidden; border: 2px solid #373044; border-radius: 4px; background: #fff; box-shadow: 3px 3px 0 #d6cfe0; }
.image-panel { position: relative; background: #eee9f4; }
.photo-link { display: block; }
.photo { display: block; width: 100%; height: auto; aspect-ratio: 1.42; }
.item-tag { position: absolute; top: 11px; left: 11px; padding: 4px 8px; border: 1px solid #756287; border-radius: 2px; background: #eee3ff; color: #40314d; font: 400 13px/1.15 SavePixel, sans-serif; pointer-events: none; }
.item-tag.fresh { background: #dcf3be; border-color: #8caa76; color: #2e4b32; }
.item-tag.hit { background: #fff0c8; border-color: #b59862; color: #5f4425; }
.details-link { display: block; padding: 15px 17px 14px; border-top: 1.5px solid #484050; }
.product-name { display: block; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; font-size: 17px; color: #282236; font-weight: 700; }
.spec { display: block; margin-top: 5px; color: #756d80; font-size: 12px; line-height: 1.5; }
.price-row { display: flex; align-items: center; justify-content: space-between; margin-top: 13px; }
.price { font: 400 25px/1 SavePixel, monospace; color: #6945a3; }
.yen { font-size: 17px; padding-right: 3px; }
.more { width: 18px; height: 18px; }
@media (min-width: 961px) {
  .info { display: grid; align-items: baseline; grid-template-columns: minmax(0, 1fr) auto; column-gap: 8px; }
  .product-name { grid-column: 1; grid-row: 1; }
  .spec { grid-column: 1/-1; grid-row: 2; }
  .price-row { grid-column: 2; grid-row: 1; margin-top: 0; }
  .price { font-size: 23px; }
  .more { display: none; }
}
@media (hover:hover) { .item-card:hover { border-color: #6945a3; box-shadow: 3px 3px 0 #ae9dc7; } }
@media (max-width: 650px) {
  .photo { aspect-ratio: 1.18; }
  .item-tag { top: 7px; left: 7px; font-size: 11px; padding: 3px 5px; }
  .details-link { padding: 10px 10px 11px; }
  .product-name { font-size: 14px; }
  .spec { font-size: 11px; }
  .price-row { margin-top: 9px; }
  .price { font-size: 22px; }
  .yen { font-size: 14px; }
  .more { width: 14px; height: 14px; }
}
</style>
