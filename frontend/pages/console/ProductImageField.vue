<template>
  <view class="image-field">
    <view class="field-head">
      <text>{{ label }}</text>
      <button v-if="modelValue" class="remove-image" role="button" tabindex="0" :aria-label="'移除' + label"
        :disabled="disabled" @click="replace('')">移除图片</button>
    </view>
    <view class="drop-zone" :class="{ dragging }">
      <button class="image-button" role="button" tabindex="0" :disabled="disabled" :aria-label="action + label" @click="choose">
        <image v-if="src" class="preview" :src="src" mode="aspectFit" :alt="label" />
        <image v-else class="placeholder-icon" src="/static/market/icons/package.svg" mode="aspectFit" />
        <view class="prompt">
          <!-- #ifdef H5 -->
          <text class="action">{{ dragging ? '松开以放入图片' : modelValue ? '拖入新图，或点击更换' : '拖入图片，或点击选择' }}</text>
          <!-- #endif -->
          <!-- #ifndef H5 -->
          <text class="action">{{ action }}图片</text>
          <!-- #endif -->
          <text class="hint">JPG、PNG、WebP · 单张最多 10 MB</text>
        </view>
      </button>
    </view>
    <text v-if="error" class="image-error" role="alert">{{ error }}</text>
  </view>
</template>

<script>
import { productImageUrl } from '@/data/api.js'

export default {
  props: { label: { type: String, required: true }, modelValue: [String, Object], disabled: Boolean },
  emits: ['update:modelValue'],
  data: () => ({ dragging: false, error: '', localUrl: '' }),
  computed: {
    action() { return this.modelValue ? '更换' : '选择' },
    src() { return typeof this.modelValue === 'string' ? productImageUrl(this.modelValue) : this.modelValue?.preview }
  },
  // #ifdef H5
  mounted() {
    // uni-app 包装的事件不保留 DataTransfer，浏览器文件拖放使用原生事件。
    const zone = this.$el.querySelector('.drop-zone')
    zone.addEventListener('dragover', this.dragOver)
    zone.addEventListener('dragleave', this.dragLeave)
    zone.addEventListener('drop', this.drop)
  },
  beforeUnmount() {
    const zone = this.$el.querySelector('.drop-zone')
    zone.removeEventListener('dragover', this.dragOver)
    zone.removeEventListener('dragleave', this.dragLeave)
    zone.removeEventListener('drop', this.drop)
    this.releasePreview()
  },
  // #endif
  methods: {
    releasePreview() {
      // #ifdef H5
      if (this.localUrl) URL.revokeObjectURL(this.localUrl)
      this.localUrl = ''
      // #endif
    },
    replace(value) {
      this.releasePreview()
      this.error = ''
      this.$emit('update:modelValue', value)
    },
    choose() {
      if (this.disabled) return
      uni.chooseImage({
        count: 1, sourceType: ['album'], sizeType: ['original'],
        // #ifdef H5
        extension: ['.jpg', '.jpeg', '.png', '.webp'],
        // #endif
        success: result => {
          // #ifdef H5
          this.select(result.tempFiles[0])
          // #endif
          // #ifndef H5
          this.select(result.tempFiles[0], result.tempFilePaths[0])
          // #endif
        },
        fail: e => { if (!e.errMsg?.includes('cancel')) this.error = '无法选择图片，请重试' }
      })
    },
    // #ifdef H5
    dragOver(event) {
      event.preventDefault()
      this.dragging = !this.disabled
      event.dataTransfer.dropEffect = this.disabled ? 'none' : 'copy'
    },
    dragLeave(event) {
      if (!event.currentTarget.contains(event.relatedTarget)) this.dragging = false
    },
    drop(event) {
      event.preventDefault()
      event.stopPropagation()
      this.dragging = false
      if (this.disabled) return
      const files = event.dataTransfer?.files
      if (files?.length === 1) this.select(files[0])
      else this.error = '请一次拖入一张图片'
    },
    // #endif
    select(file, preview) {
      if (this.disabled) return
      if (!file || file.size > 10 * 1024 * 1024) { this.error = '请选择 10 MB 以内的图片'; return }
      // #ifdef H5
      if (!['image/jpeg', 'image/png', 'image/webp'].includes(file.type) &&
          (file.type || !/\.(jpe?g|png|webp)$/i.test(file.name))) {
        this.error = '请选择 JPG、PNG 或 WebP 图片'
        return
      }
      preview = URL.createObjectURL(file)
      // #endif
      this.replace({ preview, file })
      // #ifdef H5
      this.localUrl = preview
      // #endif
    }
  }
}
</script>

<style scoped>
.image-field { min-width: 0; }
.field-head { display: flex; align-items: baseline; justify-content: space-between; gap: 8px; min-height: 24px; font-size: 14px; font-weight: 600; }
.remove-image { width: auto; margin: 0; padding: 2px 0; background: transparent; color: #755869; font-size: 12px; line-height: 1.4; }
.remove-image::after, .image-button::after { border: 0; }
.drop-zone { border: 1.5px dashed #a293b4; border-radius: 4px; background: #faf9fc; }
.drop-zone.dragging, .drop-zone:focus-within { border-color: #7046c9; background: #f0e9fc; }
.image-button { display: flex; align-items: center; justify-content: center; flex-wrap: wrap; gap: 10px 16px; width: 100%; min-height: 102px; margin: 0; padding: 12px; background: transparent; line-height: 1.5; }
.preview { width: 92px; height: 82px; background: #fff; border-radius: 3px; }
.placeholder-icon { width: 30px; height: 30px; opacity: .65; }
.prompt { text-align: left; }
.action, .hint, .image-error { display: block; }
.action { font-size: 14px; font-weight: 600; color: #56368c; }
.hint, .image-error { margin-top: 3px; color: #685e73; font-size: 12px; }
.image-error { color: #942e47; }
</style>
