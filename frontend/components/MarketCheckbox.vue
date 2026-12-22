<template>
  <view class="market-checkbox" :class="{ 'is-checked': modelValue, 'is-disabled': disabled }">
    <!-- #ifdef H5 -->
    <component :is="'label'" class="checkbox-label">
      <component :is="'input'" type="checkbox" class="checkbox-input" :aria-label="label"
        :checked="modelValue" :disabled="disabled" @change="changeInput" />
      <view class="checkbox-square" aria-hidden="true"></view>
      <text v-if="showLabel" class="checkbox-text">{{ label }}</text>
    </component>
    <!-- #endif -->
    <!-- #ifndef H5 -->
    <checkbox-group @change="$emit('update:modelValue', $event.detail.value.length > 0)">
      <label class="checkbox-label">
        <checkbox class="checkbox-input" value="checked" :aria-label="label" :checked="modelValue" :disabled="disabled" />
        <view class="checkbox-square" aria-hidden="true"></view>
        <text v-if="showLabel" class="checkbox-text">{{ label }}</text>
      </label>
    </checkbox-group>
    <!-- #endif -->
  </view>
</template>

<script>
export default {
  props: {
    modelValue: { type: Boolean, default: false },
    label: { type: String, required: true },
    showLabel: Boolean,
    disabled: Boolean
  },
  emits: ['update:modelValue'],
  methods: {
    // #ifdef H5
    /**
     * 把浏览器的勾选意图交给父组件，由父组件确认后再更新显示。
     * @param {Event} event 原生复选框触发的 change 事件
     */
    changeInput(event) {
      const checked = event.target.checked
      // 浏览器在派发 change 前已切换 checked，先恢复当前值以等待父组件确认。
      event.target.checked = this.modelValue
      this.$emit('update:modelValue', checked)
    }
    // #endif
  }
}
</script>

<style scoped>
.market-checkbox { display: inline-flex; flex: none; vertical-align: middle; }
.checkbox-label { position: relative; display: inline-flex; box-sizing: border-box; align-items: center; justify-content: center; gap: 6px; min-width: 44px; min-height: 44px; padding: 0 6px; cursor: pointer; }
.is-disabled .checkbox-label { cursor: default; }
.checkbox-input { position: absolute; z-index: 1; top: 0; left: 0; width: 44px; height: 100%; margin: 0; opacity: 0; cursor: inherit; }
.checkbox-text { color: #58318f; font-size: 14px; white-space: nowrap; }
.checkbox-square {
  position: relative; box-sizing: border-box; flex: none; width: 22px; height: 22px; border: 2px solid #6945a3; border-radius: 3px;
  background: #fff; pointer-events: none; transition: background-color .14s;
}
.checkbox-input:focus-visible + .checkbox-square { outline: 2px solid #7046d8; outline-offset: 3px; }
.checkbox-square::after {
  content: ''; position: absolute; left: 6px; top: 2px; width: 5px; height: 10px;
  border: solid #fff; border-width: 0 2px 2px 0; opacity: 0; transform: rotate(45deg) scale(.5);
  transition: transform .15s ease-out, opacity .12s;
}
.is-checked .checkbox-square { background: #7046d8; animation: checkbox-pop .2s ease-out; }
.is-checked .checkbox-square::after { opacity: 1; transform: rotate(45deg) scale(1); }
@keyframes checkbox-pop {
  0% { transform: scale(.88); }
  60% { transform: scale(1.14); }
  100% { transform: scale(1); }
}
@media (prefers-reduced-motion: reduce) {
  .checkbox-square, .checkbox-square::after, .is-checked .checkbox-square { animation: none; transition: none; }
}
</style>
