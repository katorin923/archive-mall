<template>
  <view class="login-page">
    <SiteHeader />
    <view class="login-content sp-shell">
      <shop-link class="back" url="/pages/account/index" open-type="reLaunch">‹ 返回个人中心</shop-link>
      <view class="panel">
        <view class="panel-heading">
          <image src="/static/market/icons/brand.svg" mode="aspectFit" />
          <text class="title">{{ account ? '我的账户' : (registering ? '创建玩家账户' : '玩家登录') }}</text>
        </view>
        <view v-if="account">
          <text class="account">{{ account }}</text>
          <button class="primary" :disabled="busy" @click="logout">退出登录</button>
        </view>
        <form v-else @submit="submitForm">
          <label><text>账号</text><input v-model="username" :maxlength="registering ? 16 : 64" placeholder="请输入用户名" /></label>
          <label><text>密码</text><input v-model="password" password :maxlength="-1" placeholder="请输入密码" confirm-type="done" @confirm="submitForm" /></label>
          <template v-if="registering">
            <text class="hint">账号为 6–16 位英文字母、数字或半角符号。密码为 8–16 个字符。</text>
            <label><text>手机号</text><input v-model="phone" type="number" :maxlength="11" :disabled="busy || sending" placeholder="请输入 11 位手机号" @input="code = ''; message = ''" /></label>
            <view class="code-row">
              <label><text>验证码</text><input v-model="code" type="number" :maxlength="6" :disabled="busy || sending" placeholder="6 位验证码" confirm-type="done" @confirm="submitForm" /></label>
              <button class="send-code" :disabled="busy || sending" @click="sendCode">{{ sending ? '发送中…' : '发送验证码' }}</button>
            </view>
            <text v-if="message" class="hint error" role="alert">{{ message }}</text>
            <text v-else class="hint">发送后自动填入，有效期 1 分钟。</text>
          </template>
          <button class="primary" form-type="submit" :disabled="busy || sending" :loading="busy">{{ registering ? '创建账户' : '登录' }}</button>
        </form>
        <button v-if="!account" class="switch-mode" :disabled="busy || sending" @click="switchMode">{{ registering ? '已有账户，返回登录' : '注册新账户' }}</button>
        <text v-if="!registering && message" class="message" role="status">{{ message }}</text>
      </view>
    </view>
    <SiteTabs active="account" />
  </view>
</template>

<script>
  import SiteHeader from '@/components/SiteHeader.vue'
  import SiteTabs from '@/components/SiteTabs.vue'
	import { accountPages, accountRequest, currentUsername, endSession, sessionKey, setSession, validPassword } from '@/data/account.js'

	export default {
		components: { SiteHeader, SiteTabs },
		data() {
			return {
				registering: false, username: '', password: '', phone: '', code: '', sending: false,
				account: '', message: '', busy: false, nextPage: '', actionLogin: false, actionReady: false
			}
		},
		computed: {
			validPhone() { return /^1[3-9][0-9]{9}$/.test(this.phone) }
		},
		/**
		 * 识别登录来源，并在本地已有令牌时向服务端确认身份。
		 * @param {object} [options] 路由参数，next 指定登录后的页面或待继续的购物操作
		 */
		async onLoad(options = {}) {
			this.actionLogin = options.next === 'action'
			if (Object.prototype.hasOwnProperty.call(accountPages, options.next)) this.nextPage = accountPages[options.next]
			if (!uni.getStorageSync(sessionKey)) return
			this.busy = true
			try {
				await this.loadAccount()
			} catch {
				this.message = '无法获取账户信息，请检查网络后重试'
			} finally {
				this.busy = false
			}
		},
		// 页面隐藏和卸载都可能结束购物流程发起的登录，结果只回传一次。
		onHide() { this.finishActionLogin() },
		onUnload() { this.finishActionLogin() },
		methods: {
			// 确认过账号时回传成功，中途离开时让发起方结束等待。
			finishActionLogin() {
				if (!this.actionLogin) return
				this.getOpenerEventChannel().emit('actionLoginFinished', this.actionReady)
				this.actionLogin = false
			},
			// 切换登录与注册时保留账号，清除密码及上个模式的提示。
			switchMode() {
				this.registering = !this.registering
				this.password = ''
				this.phone = ''
				this.code = ''
				this.message = ''
			},
			async sendCode() {
				if (this.busy || this.sending) return
				if (!this.validPhone) {
					this.message = '请输入正确的 11 位手机号'
					return
				}
				this.sending = true
				this.message = ''
				this.code = ''
				try {
					const result = await accountRequest('/api/register/code', 'POST', { phone: this.phone })
					if (result.statusCode !== 200 || !/^[0-9]{6}$/.test(result.data?.code)) {
						throw new Error('验证码发送失败')
					}
					this.code = result.data.code
				} catch {
					this.message = '验证码发送失败，请重试'
				} finally {
					this.sending = false
				}
			},
			// 键盘提交和按钮提交都走当前模式对应的账号接口。
			submitForm() {
				if (this.registering) return this.register()
				return this.login()
			},
			// 注册成功后回到登录模式供用户输入密码。
			async register() {
				if (this.busy || this.sending) return
				const username = this.username
				if (!/^[!-~]{6,16}$/.test(username)) {
					this.message = '账号须为 6–16 位英文字母、数字或半角符号'
					return
				}
				if (!validPassword(this.password)) {
					this.message = '密码须为 8–16 个字符'
					return
				}
				if (!this.validPhone) {
					this.message = '请输入正确的 11 位手机号'
					return
				}
				if (!/^[0-9]{6}$/.test(this.code)) {
					this.message = '请先获取 6 位验证码'
					return
				}
				this.busy = true
				this.message = ''
				try {
					const result = await accountRequest('/api/register', 'POST', {
						username, password: this.password, phone: this.phone, code: this.code
					})
					if (result.statusCode === 201) {
						this.switchMode()
						this.username = username
						this.message = '注册成功，请输入密码登录'
					} else if (result.statusCode === 409) {
						this.code = ''
						this.message = '用户名已被使用，请更换用户名并重新获取验证码'
					} else if (result.statusCode === 422) {
						this.code = ''
						this.message = '验证码错误或已过期，请重新获取'
					} else if (result.statusCode === 400) {
						this.message = '请检查账号、密码和手机号格式'
					} else {
						throw new Error('注册失败')
					}
				} catch {
					this.message = '无法完成注册，请检查网络和服务后重试'
				} finally {
					this.busy = false
				}
			},
			// 获取登录名后，购物操作返回调用页，指定了 next 的普通登录前往对应页面。
			async loadAccount() {
				this.account = await currentUsername()
				if (!this.account) {
					this.message = '请使用商城用户账号登录'
				} else if (this.actionLogin) {
					this.actionReady = true
					uni.navigateBack()
				} else if (this.nextPage) {
					const pages = getCurrentPages()
					const previous = pages[pages.length - 2]
					if (previous && '/' + previous.route === this.nextPage) uni.navigateBack()
					else uni.redirectTo({ url: this.nextPage })
				}
			},
			// 登录成功响应没有正文，按忽略大小写的头名读取会话令牌。
			async login() {
				if (this.busy) return
				if (!this.username.trim() || !this.password) {
					this.message = '请输入账号和密码'
					return
				}
				this.message = ''
				this.busy = true
				try {
					const result = await accountRequest('/api/login', 'POST', { username: this.username.trim(), password: this.password })
					if (result.statusCode === 401) {
						this.message = '账号或密码错误'
						return
					}
					if (result.statusCode === 403) {
						this.message = '此入口仅供商城用户登录，员工请从控制台登录'
						return
					}
					const key = Object.keys(result.header || {}).find(name => name.toLowerCase() === 'x-auth-token')
					if (result.statusCode !== 204 || !key) throw new Error('登录失败')
					setSession(result.header[key])
					this.password = ''
					await this.loadAccount()
				} catch {
					this.message = '无法完成登录，请检查网络和服务后重试'
				} finally {
					this.busy = false
				}
			},
			// 服务端确认退出后清空本页的账号展示。
			async logout() {
				if (this.busy) return
				this.busy = true
				try {
					await endSession()
					this.account = ''
					this.message = ''
				} catch {
					this.message = '退出失败，请重试'
				} finally {
					this.busy = false
				}
			}
		}
	}
</script>

<style scoped>
.login-page { min-height: 100vh; background: #f8f7fc; }
.login-content { padding: 28px 0 calc(100px + env(safe-area-inset-bottom)); }
.back { display: inline-flex; margin-bottom: 28px; color: #5a4575; font-size: 14px; }
.panel { width: 100%; max-width: 420px; margin: 4vh auto 0; padding: 30px; border: 2px solid #302940; border-radius: 4px; background: #fff; box-shadow: 5px 5px 0 #cebddf; }
.panel-heading { display: flex; align-items: center; gap: 14px; margin-bottom: 26px; }
.panel-heading image { width: 36px; height: 36px; }
.title { font: 400 29px/1.25 SavePixel, sans-serif; }
label, .account { display: block; margin-bottom: 17px; font-size: 14px; font-weight: 600; }
input { height: 43px; margin-top: 8px; padding: 0 12px; border: 1.5px solid #b3a7c0; border-radius: 2px; background: #faf9fc; font-size: 15px; }
.code-row { display: flex; align-items: flex-end; gap: 10px; margin-bottom: 8px; }
.code-row label { flex: 1; min-width: 0; margin-bottom: 0; }
.send-code { height: 43px; padding: 0 12px; border: 1.5px solid #68479c; border-radius: 2px; background: #f3edff; color: #593783; font-size: 14px; line-height: 40px; }
.primary { width: 100%; height: 42px; border: 2px solid #302940; border-radius: 2px; background: #d3f791; color: #302940; font: 400 18px/38px SavePixel, sans-serif; box-shadow: 2px 2px 0 #302940; }
.switch-mode { margin: 15px auto 0; padding: 5px; background: transparent; color: #68479c; font-size: 14px; line-height: 1.5; }
.hint, .message { display: block; font-size: 13px; line-height: 1.7; }
.hint { margin-bottom: 16px; color: #6e6377; }
.hint.error { color: #a63343; }
.message { margin-top: 16px; color: #88485b; }
@media (max-width: 650px) {
  .login-content { padding-top: 20px; }
  .panel { margin-top: 4px; padding: 22px; }
}
</style>
