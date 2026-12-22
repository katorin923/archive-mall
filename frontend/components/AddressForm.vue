<template>
  <form class="address-form" :class="{ embedded }" @submit="submit">
    <view class="contact-fields">
      <label class="field">
        <text>收货人</text>
        <input v-model="recipient" aria-label="收货人" placeholder="收货人姓名" :maxlength="64" :disabled="busy" />
      </label>
      <label class="field">
        <text>联系电话</text>
        <input v-model="phone" aria-label="联系电话" type="text" inputmode="tel" placeholder="收货人联系电话" :maxlength="24" :disabled="busy" />
      </label>
    </view>
    <label class="field">
      <text>所在地区</text>
      <input v-model="region" aria-label="所在地区" placeholder="省、市、区 / 县" :maxlength="128" :disabled="busy" />
    </label>
    <label class="field">
      <text>详细地址</text>
      <textarea v-model="detail" aria-label="详细地址" placeholder="街道、小区、楼栋和门牌号" :maxlength="255" :disabled="busy" />
    </label>
    <text v-if="validation || failure" class="form-error" role="alert">{{ validation || failure }}</text>
    <view class="form-actions">
      <button class="market-action" form-type="submit" :loading="busy" :disabled="busy">保存地址</button>
      <button class="plain-control cancel" :disabled="busy" @click="$emit('cancel')">取消</button>
    </view>
  </form>
</template>

<script>
export default {
  props: {
    initial: { type: Object, required: true },
    embedded: Boolean,
    busy: Boolean,
    failure: String
  },
  emits: ['save', 'cancel'],
  // 编辑时从原地址复制字段，新增时以空值起步，草稿由表单自己维护。
  data() {
    const { recipient = '', phone = '', region = '', detail = '' } = this.initial
    return { recipient, phone, region, detail, validation: '' }
  },
  methods: {
    // 提交前去掉电话里的空格和连字符，通过校验才把四个收货字段交给父组件。
    submit() {
      if (this.busy) return
      const recipient = this.recipient.trim()
      const phone = this.phone.replace(/[\s-]/g, '')
      const region = this.region.trim()
      const detail = this.detail.trim()
      if (!recipient) this.validation = '请填写收货人姓名'
      else if (!/^\+?[0-9]{6,15}$/.test(phone)) this.validation = '请输入 6 至 15 位联系电话，可带 + 区号'
      else if (!region) this.validation = '请填写所在地区'
      else if (!detail) this.validation = '请填写详细地址'
      else {
        this.validation = ''
        this.$emit('save', { recipient, phone, region, detail })
      }
    }
  }
}
</script>

<style scoped>
@import '../styles/market-interior.css';
.address-form { display: block; padding: 26px; border: 2px solid #383049; border-radius: 4px; background: #fff; }
.contact-fields { display: grid; grid-template-columns: 1fr 1fr; gap: 18px; }
.field { display: block; min-width: 0; margin-bottom: 20px; font-size: 14px; font-weight: 600; }
.field input, .field textarea { box-sizing: border-box; width: 100%; margin-top: 8px; padding: 10px 12px; border: 1px solid #a99eb8; border-radius: 3px; background: #fbfafd; color: #29263d; font-size: 15px; font-weight: 400; }
.field input { height: 44px; }
.field textarea { height: 88px; line-height: 1.5; }
.field :focus-within { border-color: #7046d8; }
.form-error { display: block; margin-bottom: 14px; color: #9a2d40; font-size: 14px; }
.form-actions { display: flex; align-items: center; gap: 14px; }
.cancel { padding: 10px 14px; color: #574769; }
@media (max-width: 560px) {
  .address-form { padding: 18px 15px; }
  .contact-fields { grid-template-columns: minmax(0, 1fr); gap: 0; }
}
.address-form.embedded { padding: 0; border: 0; }
.embedded .contact-fields { grid-template-columns: minmax(0, 1fr); gap: 0; }
</style>
