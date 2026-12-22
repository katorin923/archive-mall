<template>
  <view class="sheet">
    <text v-if="message" class="notice" role="status">{{ message }}</text>
    <view v-if="generated" class="sheet">
      <text class="name">{{ target.username }} 的新密码</text>
      <text selectable class="secret">{{ generated }}</text>
      <button class="secondary" @click="close">已保存，关闭</button>
    </view>
    <template v-else-if="mode">
      <view class="toolbar"><text class="section-name">{{ mode === 'new' ? '新增补货员' : '重置密码' }}</text>
        <button class="secondary" :disabled="busy" @click="close">返回列表</button></view>
      <form @submit="save">
        <template v-if="mode === 'new'">
          <label>用户名<input v-model="username" placeholder="6–16 位可见半角字符" maxlength="16" /></label>
          <label>姓名（选填）<input v-model="displayName" placeholder="员工姓名" maxlength="64" /></label>
        </template>
        <text v-else class="name">{{ target.username }}</text>
        <label>{{ mode === 'new' ? '初始密码' : '新密码（留空自动生成）' }}<input v-model="password" password :maxlength="-1" placeholder="请输入 8–16 个字符" /></label>
        <button class="market-action" form-type="submit" :disabled="busy">{{ mode === 'new' ? '创建账号' : '确认重置' }}</button>
      </form>
    </template>
    <template v-else>
      <view class="toolbar"><text class="section-name">补货员列表</text><view class="buttons">
        <button class="secondary" :disabled="busy" @click="refresh">刷新</button>
        <button class="market-action" :disabled="busy" @click="open('new')">新增补货员</button></view></view>
      <text v-if="loading || loadFailed || !rows.length" class="meta">{{ loading ? '正在读取…' : loadFailed ? '读取失败，请刷新' : '暂无补货员' }}</text>
      <view v-for="row in rows" :key="row.id" class="row">
        <view><text class="name">{{ row.username }}</text><text class="meta">{{ row.displayName || row.username }} · {{ row.enabled ? '使用中' : '已停用' }}</text></view>
        <view v-if="row.enabled" class="buttons"><button class="secondary" :disabled="busy" @click="open('reset', row)">重置密码</button>
          <button class="secondary danger" :disabled="busy" @click="disable(row)">停用</button></view>
      </view>
    </template>
  </view>
</template>

<script>
import { validPassword } from '@/data/account.js'
import { consoleRequest, confirmAction, panelRequests } from './requests.js'

export default {
  mixins: [panelRequests],
  data: () => ({ rows: [], mode: '', target: null, username: '', displayName: '', password: '', generated: '' }),
  mounted() { this.refresh() },
  methods: {
    close() { this.mode = ''; this.target = null; this.generated = ''; this.password = ''; this.message = '' },
    open(mode, row = null) { this.close(); this.mode = mode; this.target = row; this.username = ''; this.displayName = '' },
    async load() {
      this.loading = true
      this.loadFailed = false
      try { this.rows = await consoleRequest('/stockers') }
      catch (e) { this.rows = []; this.loadFailed = true; throw e }
      finally { this.loading = false }
    },
    refresh() { this.run(() => this.load()) },
    save() {
      if (this.mode === 'new' && !/^[!-~]{6,16}$/.test(this.username)) { this.message = '用户名须为 6–16 位可见半角字符'; return }
      if ((this.mode === 'new' || this.password) && !validPassword(this.password)) {
        this.message = '密码须为 8–16 个字符'
        return
      }
      this.run(async () => {
        if (this.mode === 'new') {
          try { await consoleRequest('/stockers', 'POST', { username: this.username, displayName: this.displayName, password: this.password }) }
          catch (e) { if (e.statusCode !== 409) throw e; this.message = '用户名已被使用'; return }
          this.close()
          this.message = '补货员账号已创建'
          await this.load()
        } else {
          const result = await consoleRequest('/stockers/' + this.target.id + '/password', 'POST', this.password ? { password: this.password } : {})
          this.password = ''
          if (result.initialPassword) this.generated = result.initialPassword
          else { this.close(); this.message = '密码已重置' }
        }
      })
    },
    disable(row) {
      this.run(async () => {
        if (!await confirmAction('停用补货员', '确认停用“' + row.username + '”并使其登录会话失效吗？')) return
        await consoleRequest('/stockers/' + row.id + '/disable', 'POST')
        this.message = '账号已停用'
        await this.load()
      })
    }
  }
}
</script>

<style scoped>
@import '../../styles/market-interior.css';
@import './console.css';
</style>
