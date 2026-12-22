// H5 使用同源路径，其他平台默认访问本机的后端服务。
let baseUrl = 'http://127.0.0.1:8080'
// #ifdef H5
baseUrl = ''
// #endif

export { baseUrl }

/**
 * 给后端托管的商品图片补上当前平台使用的服务地址。
 * @param {string} path 商品文档中的图片地址
 * @returns {string} 可交给图片组件的地址，静态资源和外部地址沿用原值
 */
export function productImageUrl(path) {
  return path && path.startsWith('/media/products/') ? baseUrl + path : path
}
