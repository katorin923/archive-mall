import { ref } from 'vue'
import { baseUrl } from './api.js'
import { catalogItem } from './market.js'

/**
 * 请求一页商品，先核对返回的列表和总数字段，再交给页面合并。
 * @param {object} params 关键词、分类、排序、页码及每页条数
 * @returns {Promise<object>} 含 items 和 total 的分页响应
 */
function requestPage(params) {
  return new Promise((resolve, reject) => {
    uni.request({
      url: baseUrl + '/api/products/search',
      data: params,
      timeout: 10000,
      success: ({ statusCode, data }) => {
        if (statusCode === 200 && data && Array.isArray(data.items) && Number.isSafeInteger(data.total)) resolve(data)
        else reject(new Error('商品列表加载失败'))
      },
      fail: reject
    })
  })
}

/**
 * 为一个页面维护独立的搜索条件、匹配总数和加载进度。
 * @param {number} pageSize 每次向后端请求的商品条数
 * @returns {object} 商品列表、总数、首屏与翻页状态，以及发起搜索和翻页的方法
 */
export function useProductSearch(pageSize) {
  const catalogItems = ref([])
  const catalogTotal = ref(0)
  const catalogState = ref('loading')
  const moreState = ref('done')
  let criteria
  let nextPage

  /**
   * 仅合并当前搜索的响应。请求期间若用户更换筛选条件，旧响应会被丢弃。
   * @param {number} page 从 1 开始的页码
   */
  async function loadPage(page) {
    const requestedCriteria = criteria
    try {
      const { items, total } = await requestPage({ ...requestedCriteria, page, pageSize })
      if (requestedCriteria !== criteria) return
      // 两次翻页之间目录可能变动，已展示的商品无需再加入列表。
      const existingIds = new Set(catalogItems.value.map(item => item.id))
      catalogItems.value.push(...items.filter(row => !existingIds.has(row._id)).map(catalogItem))
      catalogTotal.value = total
      nextPage = page + 1
      catalogState.value = 'ready'
      moreState.value = page * pageSize < total ? 'ready' : 'done'
    } catch {
      if (requestedCriteria !== criteria) return
      if (page === 1) catalogState.value = 'error'
      else moreState.value = 'error'
    }
  }

  /**
   * 更换搜索条件时清空旧列表，并从第一页加载。
   * @param {object} [params] 后端支持的 q、category 和 sort 条件
   */
  function searchCatalog(params = {}) {
    criteria = { ...params }
    catalogItems.value = []
    catalogTotal.value = 0
    catalogState.value = 'loading'
    moreState.value = 'done'
    return loadPage(1)
  }

  // 仅在还有下一页或上次翻页失败时发起请求，连点加载按钮也只请求一次。
  function loadNextPage() {
    if (moreState.value !== 'ready' && moreState.value !== 'error') return
    moreState.value = 'loading'
    return loadPage(nextPage)
  }

  return { catalogItems, catalogTotal, catalogState, moreState, searchCatalog, loadNextPage }
}
