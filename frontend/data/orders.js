export const orderStates = {
  PENDING_PAYMENT: '待付款', CLOSING: '关单中', PENDING_SHIPMENT: '待发货',
  PENDING_RECEIPT: '待收货', COMPLETED: '已完成', CLOSED: '已关闭',
  REFUNDING: '退款中', AWAITING_RETURN: '等待退货验收'
}
export const orderUrl = number => '/pages/orders/detail?orderNo=' + encodeURIComponent(number)
export function money(value) {
  const [units, fraction = ''] = String(value).split('.')
  return units + '.' + fraction.padEnd(2, '0')
}
