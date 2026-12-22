import { LoginRequired, memberRequest, withMemberSession } from '@/data/account.js'
import { baseUrl } from '@/data/api.js'

export const consoleRequest = (path, method = 'GET', body) => memberRequest('/api/console' + path, method, body)

export async function uploadProductImage(image) {
  const result = await withMemberSession(token => new Promise((resolve, reject) => {
    uni.uploadFile({
      url: baseUrl + '/api/console/product-images', name: 'file', filePath: image.preview,
      // #ifdef H5
      file: image.file,
      // #endif
      header: { 'X-Auth-Token': token }, timeout: 60000, success: resolve, fail: reject
    })
  }))
  const { image: path } = typeof result === 'string' ? JSON.parse(result) : result
  if (!path?.startsWith('/media/products/uploads/')) throw new Error('未取得图片地址')
  return path
}

export function confirmAction(title, content) {
  return new Promise(resolve => uni.showModal({
    title, content, confirmText: '确认', cancelText: '取消',
    success: result => resolve(result.confirm), fail: () => resolve(false)
  }))
}

export const panelRequests = {
  emits: ['expired'],
  data: () => ({ busy: false, message: '', loading: true, loadFailed: false }),
  methods: {
    async run(action) {
      if (this.busy) return
      this.busy = true
      this.message = ''
      try { await action() }
      catch (error) {
        if (error instanceof LoginRequired || error.statusCode === 403) this.$emit('expired')
        else this.message = this.errorText(error)
      } finally { this.busy = false }
    },
    errorText(error) {
      if (error.userMessage) return error.userMessage
      if (error.statusCode === 409) return '当前状态与操作冲突，请刷新后核对'
      if (error.statusCode === 400) return '请检查输入内容及格式'
      if (error.statusCode === 404) return '记录已变更，请刷新'
      return '请求未确认，请检查网络后重试'
    }
  }
}

export function formatTime(value) {
  if (!value) return '—'
  const time = new Date(value)
  const pad = n => String(n).padStart(2, '0')
  return time.getFullYear() + '-' + pad(time.getMonth() + 1) + '-' + pad(time.getDate())
    + ' ' + pad(time.getHours()) + ':' + pad(time.getMinutes())
}
