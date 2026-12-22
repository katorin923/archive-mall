<template>
  <view class="assistant">
    <button v-if="!open" class="launcher" @tap="open = true">✦ AI 导购</button>
    <view v-else class="window">
      <view class="heading">
        <text>✦ 存档商店 · AI 导购</text>
        <button class="fold" @tap="open = false">收起</button>
      </view>
      <scroll-view class="history" scroll-y :scroll-into-view="'end-' + messages.length">
        <view class="bubble">想买点什么？告诉我预算和需求，我来帮你查商品。</view>
        <button v-if="!messages.length" class="sample" @tap="send(sample)">{{ sample }}</button>
        <view v-for="(item, i) in messages" :key="i" class="bubble" :class="{ mine: item.mine }">
          <text selectable>{{ item.text }}</text>
        </view>
        <view v-if="waiting" class="status">正在查询…</view>
        <view v-if="error" class="status">{{ error }}<text class="retry" @tap="send(last, true)">重试</text></view>
        <view :id="'end-' + messages.length" style="height: 12px" />
      </scroll-view>
      <view class="composer">
        <input v-model="draft" placeholder="输入商品问题" :maxlength="500" confirm-type="send" @confirm="send(draft)" />
        <button class="send" :disabled="waiting || !draft.trim()" @tap="send(draft)">发送</button>
      </view>
    </view>
  </view>
</template>

<script>
let url = 'http://127.0.0.1:8000/chat'
// #ifdef H5
url = '/chat'
// #endif

export default {
  data() {
    return {
      open: false, draft: '', messages: [], history: [], waiting: false, error: '', last: '',
      sample: '300 元以内有哪些键盘？'
    }
  },
  methods: {
    send(value, retry = false) {
      const message = value.trim()
      if (!message || this.waiting) return
      if (!retry) {
        this.messages.push({ mine: true, text: message })
        this.draft = ''
      }
      this.last = message
      this.waiting = true
      this.error = ''
      // 接口只接收一个字符串，历史问答仅用于理解本轮追问。
      const question = this.history.length
        ? `以下是最近的问答记录，仅供参考。请只回答当前问题。\n${this.history.join('\n')}\n\n当前问题：${message}`
        : message
      uni.request({
        url, method: 'POST', data: { message: question }, timeout: 90000,
        success: res => {
          const reply = res.data && res.data.reply
          if (res.statusCode === 200 && typeof reply === 'string' && reply.trim()) {
            this.messages.push({ mine: false, text: reply })
            // 只保留最近 5 轮成功的原始问答，避免重试或嵌套历史。
            this.history.push(`用户：${message}\n导购：${reply}`)
            if (this.history.length > 5) this.history.shift()
          } else {
            this.error = '导购暂时无法回答，请稍后再试。'
          }
        },
        fail: () => { this.error = '连接失败，请检查导购服务和网络。' },
        complete: () => { this.waiting = false }
      })
    }
  }
}
</script>

<style scoped>
.assistant { position: fixed; right: 16px; bottom: calc(80px + env(safe-area-inset-bottom)); z-index: 40; color: #29263d; }
button { margin: 0; padding: 0 12px; font-size: 14px; line-height: 38px; border-radius: 8px; }
button::after { border: none; }
.launcher, .window { border: 2px solid #35294b; box-shadow: 3px 3px #35294b; }
.launcher, .heading, .send { background: #63419c; color: white; }
.launcher, .heading { font: 16px/42px SavePixel, sans-serif; }
.window { width: 360px; max-width: calc(100vw - 32px); background: #f8f6ff; border-radius: 14px; overflow: hidden; }
.heading, .composer { display: flex; align-items: center; justify-content: space-between; padding-left: 14px; }
.fold { background: transparent; color: white; font-family: sans-serif; }
.history { height: 330px; max-height: calc(100vh - 230px - env(safe-area-inset-bottom)); }
.bubble { width: fit-content; max-width: 82%; margin: 14px 12px 0; padding: 9px 12px; box-sizing: border-box; background: white; border: 1px solid #ded5ee; border-radius: 4px 12px 12px; font-size: 14px; line-height: 1.6; white-space: pre-wrap; overflow-wrap: anywhere; }
.mine { margin-left: auto; background: #e7dcff; border-radius: 12px 4px 12px 12px; }
.sample, .status { margin: 12px 12px 0; color: #583386; font-size: 13px; }
.sample { background: #eee6ff; text-align: left; width: fit-content; }
.retry { padding: 6px; font-weight: bold; }
.composer { gap: 8px; background: white; padding: 10px; border-top: 1px solid #ded5ee; }
input { flex: 1; min-width: 0; height: 38px; padding-left: 6px; font-size: 16px; }
.send[disabled] { background: #eeeaf4; color: #756c86; }
</style>
