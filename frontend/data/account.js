import { baseUrl } from './api.js'

// 登录响应中的 X-Auth-Token 存在此键下，供后续请求和账号切换检查共用。
export const sessionKey = 'mall.session'
export const pendingOrderKey = 'mall.checkout.pending'
// 登录页按这些键解析 next 参数，决定登录成功后的站内去向。
export const accountPages = {
  account: '/pages/account/index',
  settings: '/pages/settings/index',
  addresses: '/pages/addresses/index',
  saved: '/pages/category/index?saved=1',
  bag: '/pages/bag/index',
  orders: '/pages/orders/index'
}

/**
 * 发送账号接口请求，并保留状态码与响应头供登录、注册等调用方判断。
 * @param {string} path 以 /api/ 开头的接口路径
 * @param {string} method HTTP 方法
 * @param {object} [data] 表单字段或 JSON 请求体
 * @param {string} [contentType] 请求体格式，登录和注册默认使用表单编码
 * @returns {Promise<object>} uni.request 的完整响应，登录令牌位于响应头
 */
export function accountRequest(path, method, data, contentType = 'application/x-www-form-urlencoded') {
  const token = uni.getStorageSync(sessionKey)
  const header = { 'Content-Type': contentType }
  // 登录只提交本次凭据；角色不符时保留已有会话。
  if (token && path !== '/api/login') header['X-Auth-Token'] = token
  return new Promise((resolve, reject) => {
    uni.request({ url: baseUrl + path, method, header, data, timeout: 10000, success: resolve, fail: reject })
  })
}

/**
 * 保存或清除本地会话，并通知已挂载的组件刷新账号数据。
 * @param {string} token 登录返回的令牌，空串表示清除会话
 */
export function setSession(token) {
  if (token !== uni.getStorageSync(sessionKey)) uni.removeStorageSync(pendingOrderKey)
  if (token) uni.setStorageSync(sessionKey, token)
  else uni.removeStorageSync(sessionKey)
  uni.$emit('session-changed')
}

/** 页面据此显示登录入口，购物操作据此等待登录后重试。 */
export class LoginRequired extends Error {}

export function validPassword(password) {
  if (typeof password !== 'string') return false
  const length = Array.from(password).length
  return length >= 8 && length <= 16
}

/**
 * 携带当前令牌发起会员请求。响应到达时再次核对令牌，避免旧请求清除新会话。
 * @param {string} path 收藏、地址等会员接口的路径
 * @param {string} method HTTP 方法
 * @param {object|Array} [data] 需要以 JSON 提交的业务数据
 * @returns {Promise<*>} 成功响应的正文
 * @throws {LoginRequired} 本地缺少令牌，或服务端返回 401 且该会话已失效
 */
export function memberRequest(path, method, data) {
  return withMemberSession(() => accountRequest(path, method, data, data === undefined ? undefined : 'application/json'))
}

/** JSON 请求和文件上传共用相同的登录过期、切换账号及错误处理。 */
export async function withMemberSession(send) {
  const token = uni.getStorageSync(sessionKey)
  if (!token) throw new LoginRequired()
  const result = await send(token)
  const currentToken = uni.getStorageSync(sessionKey)
  if (result.statusCode === 401 && (!currentToken || currentToken === token)) {
    if (currentToken) setSession('')
    throw new LoginRequired()
  }
  if (currentToken !== token) throw new Error('账号已切换，请重试')
  if (result.statusCode < 200 || result.statusCode >= 300) {
    const error = new Error('操作失败')
    error.statusCode = result.statusCode
    error.data = result.data
    throw error
  }
  return result.data
}

/**
 * 查询商城用户身份，访客和员工会话返回 null。
 */
export async function currentAccount() {
  try {
    const account = await memberRequest('/api/me', 'GET')
    if (!account || !account.username) throw new Error('读取账户失败')
    return account.role === 'customer' ? account : null
  } catch (error) {
    if (error instanceof LoginRequired) return null
    throw error
  }
}

export async function currentUsername() {
  const account = await currentAccount()
  return account?.username || ''
}

export async function changePassword(currentPassword, newPassword) {
  const token = uni.getStorageSync(sessionKey)
  await memberRequest('/api/me/password', 'POST', { currentPassword, newPassword })
  if (uni.getStorageSync(sessionKey) === token) setSession('')
}

/** 通知服务端退出。收到成功或会话已过期的响应时，只清除发起请求的那次会话。 */
export async function endSession() {
  const token = uni.getStorageSync(sessionKey)
  const result = await accountRequest('/api/logout', 'POST')
  if (![204, 401].includes(result.statusCode)) throw new Error('退出失败')
  if (uni.getStorageSync(sessionKey) === token) setSession('')
}
