import { ref } from 'vue'
import { LoginRequired, memberRequest } from './account.js'
import { catalogItem } from './market.js'

// 多个购物操作同时需要登录时，共用同一次页面跳转和登录结果。
let actionLogin
/** 等待登录页通过事件通道返回结果，打开失败时按取消处理。 */
function waitForLogin() {
  if (!actionLogin) {
    actionLogin = new Promise(resolve => {
      uni.navigateTo({
        url: '/pages/login/index?next=action',
        events: { actionLoginFinished: resolve },
        fail: () => resolve(false)
      })
    }).finally(() => { actionLogin = null })
  }
  return actionLogin
}

/**
 * 执行收藏或加袋操作。需要登录时保留本次操作，登录成功后重试一次。
 * @param {string} path 包含商品 ID 的会员接口路径
 * @param {string} method 本次操作对应的 HTTP 方法
 * @returns {Promise<boolean>} 操作成功为 true，未完成登录为 false
 */
export async function shoppingAction(path, method) {
  try {
    await memberRequest(path, method)
  } catch (error) {
    if (!(error instanceof LoginRequired)) throw error
    if (!await waitForLogin()) return false
    await memberRequest(path, method)
  }
  return true
}

/**
 * 为购物袋或收藏页维护账号专属的商品列表。
 * @param {string} path 返回商品摘要列表的会员接口路径
 * @returns {object} 响应式商品列表、加载状态和刷新方法
 */
export function useShoppingList(path) {
  const items = ref([])
  const listState = ref('loading')
  let version = 0

  // 刷新时清空旧账号的列表，仅允许最后一次请求写回数据或错误状态。
  async function loadItems() {
    const request = ++version
    items.value = []
    listState.value = 'loading'
    try {
      const rows = await memberRequest(path, 'GET')
      if (request !== version) return
      items.value = rows.map(catalogItem)
      listState.value = 'ready'
    } catch (error) {
      if (request === version) listState.value = error instanceof LoginRequired ? 'guest' : 'error'
    }
  }
  return { items, listState, loadItems }
}
