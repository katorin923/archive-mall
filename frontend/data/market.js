import { ref } from 'vue'
import { baseUrl, productImageUrl } from './api.js'

const media = '/static/market'
// 每行依次提供路由分类代码、中文名、英文名和卡片底色。
const departments = [
  ['game', '游戏卡带', 'Game carts', '#ece4ff'],
  ['gear', '数码好物', 'Tech gear', '#dff1ed'],
  ['figure', '手办模型', 'Figures', '#fbe7ef'],
  ['merch', '动漫周边', 'Fan goods', '#fff0cc']
]

// 分类卡片的图标文件名与后端分类代码对应。
export const categories = departments.map(([id, name, english, color]) => ({
  id, name, english, color, icon: media + '/categories/' + id + '.svg'
}))

// 个人中心、购物袋和详情页从这份共享目录挑选推荐商品。
export const products = ref([])
export const catalogState = ref('loading')
let pendingCatalog

/**
 * 将服务端的商品摘要转换为卡片使用的字段，保留购物袋的件数等附加信息。
 * @param {object} row 包含 _id 的商品摘要
 * @returns {object} 带有前端 id 和可展示图片地址的商品
 */
export function catalogItem(row) {
  return { ...row, id: row._id, image: productImageUrl(row.image) }
}

/**
 * 多个页面同时加载目录时共用一个请求。重新显示前先确认当前可售状态。
 * @returns {Promise<void>} 目录内容和加载状态更新后的通知
 */
export function loadProducts() {
  if (pendingCatalog) return pendingCatalog
  products.value = []
  catalogState.value = 'loading'
  pendingCatalog = new Promise((resolve, reject) => {
    uni.request({
      url: baseUrl + '/api/products',
      timeout: 10000,
      success: ({ statusCode, data }) => {
        if (statusCode === 200 && Array.isArray(data)) resolve(data)
        else reject(new Error('商品列表加载失败'))
      },
      fail: reject
    })
  }).then(rows => {
    products.value = rows.map(catalogItem)
    catalogState.value = 'ready'
  }).catch(() => {
    catalogState.value = 'error'
  }).finally(() => { pendingCatalog = null })
  return pendingCatalog
}

/**
 * 生成商品详情页的站内地址。
 * @param {string} id 商品的十六进制 ID
 */
export const productUrl = id => '/pages/product/index?id=' + encodeURIComponent(id)
/**
 * 生成分类页的站内地址。
 * @param {string} [id] 分类代码，省略时进入全部分类
 */
export const categoryUrl = id => '/pages/category/index' + (id ? '?id=' + encodeURIComponent(id) : '')

