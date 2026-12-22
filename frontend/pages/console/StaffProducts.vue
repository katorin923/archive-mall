<template>
  <view>
    <ConsoleNav :active="trash ? 'trash' : 'products'" :admin="actor.role === 'admin'" @select="$emit('select', $event)">
      <view v-if="!mode" class="buttons list-actions">
        <button class="secondary" role="button" tabindex="0" :disabled="busy" @click="refresh">刷新</button>
        <button v-if="!trash" class="market-action" role="button" tabindex="0" :disabled="busy" @click="openForm('create')">＋ 新增商品</button>
      </view>
    </ConsoleNav>
    <text v-if="message && !editing" class="notice" role="status">{{ message }}</text>
    <view v-if="mode" class="sheet">
      <view class="toolbar"><text class="section-name">{{ titles[mode] }}</text><button class="secondary" :disabled="busy" @click="close">返回列表</button></view>
      <text v-if="target && !editing" class="name">{{ target.name }}</text>
      <form v-if="editing" @submit="save">
        <view class="basics">
          <ProductImageField v-model="form.image" label="商品主图" :disabled="busy" />
          <view class="form-grid">
            <label class="wide">商品名称<input v-model="form.name" :disabled="busy" placeholder="商品名称" maxlength="160" /></label>
            <label>商品分类<picker :range="categories" range-key="name" :value="categoryIndex" :disabled="busy" @change="form.category = categories[Number($event.detail.value)].id"><view class="picker">{{ categories[categoryIndex]?.name || '选择分类' }}</view></picker></label>
            <label>标签<input v-model="form.tag" :disabled="busy" placeholder="标签" maxlength="64" /></label>
            <label>规格<input v-model="form.spec" :disabled="busy" placeholder="规格" maxlength="256" /></label>
            <label>品牌<input v-model="form.brand" :disabled="busy" placeholder="品牌" maxlength="128" /></label>
          </view>
        </view>
        <label>商品描述<textarea v-model="form.description" :disabled="busy" placeholder="商品描述" maxlength="4000" /></label>
        <view class="details-editor">
          <view class="details-heading"><text class="section-name">图文详情</text><text class="meta">{{ form.details.length }} 块</text></view>
          <view v-for="(block, index) in form.details" :key="block.key" class="detail-block">
            <view class="block-head">
              <text class="name">第 {{ index + 1 }} 块</text>
              <view class="buttons block-actions">
                <button class="secondary" role="button" tabindex="0" :disabled="busy || index === 0" @click="moveBlock(index, -1)">上移</button>
                <button class="secondary" role="button" tabindex="0" :disabled="busy || index === form.details.length - 1" @click="moveBlock(index, 1)">下移</button>
                <button class="secondary danger" role="button" tabindex="0" :disabled="busy" @click="form.details.splice(index, 1)">删除块</button>
              </view>
            </view>
            <view class="block-body">
              <view>
                <ProductImageField v-model="block.image" label="详情图片" :disabled="busy" />
                <label v-if="block.image">图片说明<input v-model="block.alt" :disabled="busy" maxlength="256" placeholder="简短描述图片内容（选填）" /></label>
              </view>
              <view>
                <label>标题<input v-model="block.title" :disabled="busy" maxlength="160" placeholder="详情标题（选填）" /></label>
                <label>描述<textarea v-model="block.text" :disabled="busy" maxlength="4000" placeholder="填写这块的商品介绍（选填）" /></label>
              </view>
            </view>
          </view>
          <button class="add-block" role="button" tabindex="0" :disabled="busy || form.details.length >= 64" @click="form.details.push(newBlock())">＋ 添加详情块</button>
        </view>
        <text v-if="message" class="notice" role="status">{{ message }}</text>
        <button class="market-action form-actions" form-type="submit" role="button" tabindex="0" :disabled="busy">{{ busy ? '正在保存…' : mode === 'create' ? '保存草稿' : '保存修改' }}</button>
      </form>
      <form v-else-if="mode === 'receive'" @submit="receive">
        <label>本次增加数量<input v-model="amount" type="number" :disabled="Boolean(pendingReceipt)" placeholder="正整数" /></label>
        <text v-if="pendingReceipt" class="meta">上次入库结果待确认，可用原请求重试。</text>
        <button class="market-action" form-type="submit" :disabled="busy">确认入库</button>
      </form>
      <form v-else-if="mode === 'price'" @submit="savePrice">
        <label>售价（元）<input v-model="amount" type="digit" placeholder="最多两位小数" /></label>
        <button class="market-action" form-type="submit" :disabled="busy">保存售价</button>
      </form>
      <view v-else-if="mode === 'history'">
        <text class="page-caption">创建人 {{ target.creatorName || '未记录' }} · {{ formatTime(target.createdAt) }}</text>
        <text v-if="trash" class="meta">删除人 {{ target.deletedByName || '未记录' }} · {{ formatTime(target.deletedAt) }}</text>
        <view v-for="(entry, index) in history" :key="index" class="row">
          <text>{{ actions[entry.action] || entry.action }}{{ entry.quantity ? ' ' + entry.quantity + ' 件' : '' }}{{ entry.action === 'price' ? ' ¥' + entry.price : '' }}</text>
          <text v-if="entry.businessNo" class="meta">{{ entry.action === 'receive' ? '入库请求号' : '业务单号' }} {{ entry.businessNo }}</text>
          <text class="meta">{{ entry.actorName || '系统' }} · {{ formatTime(entry.at) }}</text>
        </view>
        <text v-if="!history.length" class="meta">暂无操作记录</text>
      </view>
    </view>
    <view v-else>
      <view v-if="loading || loadFailed || !rows.length" class="sheet meta" role="status">{{ loading ? '正在读取…' : loadFailed ? '读取失败，请刷新' : trash ? '回收站为空' : '暂无商品' }}</view>
      <view v-for="group in groups" :key="group.id" class="department">
        <view class="department-heading"><text>{{ group.name }}（{{ group.items.length }}）</text><view class="rule" /></view>
        <view class="product-grid">
          <view v-for="item in group.items" :key="item._id" class="product-card" :class="{ expanded: menuId === item._id }">
            <view class="product-media">
              <image v-if="item.image" class="product-photo" :src="productImageUrl(item.image)" :alt="item.name" mode="aspectFit" lazy-load />
              <image v-else class="missing-photo" src="/static/market/icons/package.svg" mode="aspectFit" aria-label="暂无商品图片" />
              <text class="status-tag" :class="trash ? 'deleted' : item.status">{{ trash ? '已删除' : statuses[item.status] }}</text>
              <view class="card-actions" @click.stop>
                <button :id="'more-' + item._id" class="more-button" role="button" tabindex="0" :aria-expanded="menuId === item._id"
                  :aria-label="item.name + '的更多操作'" :disabled="busy" @click="menuId = menuId === item._id ? null : item._id">•••</button>
                <view v-if="menuId === item._id" class="action-list" role="group" :aria-label="item.name + '的操作'">
                  <button v-for="action in menuActions(item)" :key="action.key" class="menu-option" role="button" tabindex="0"
                    :class="{ danger: action.key === 'delete' }" :disabled="busy || action.disabled" @click="chooseAction(action.key, item)">{{ action.label }}</button>
                </view>
              </view>
            </view>
            <view class="product-info">
              <text class="product-name" :title="item.name">{{ item.name }}</text>
              <text class="product-price" :class="{ pending: item.price == null }">{{ item.price == null ? '待定价' : '¥' + item.price }}</text>
              <view class="product-meta"><text v-if="item.spec" class="spec">{{ item.spec }}</text><text class="stock">在库 {{ item.stock }}</text><text v-if="item.locked != null" class="stock">锁定 {{ item.locked }} · 可售 {{ item.availableStock }}</text></view>
            </view>
          </view>
        </view>
      </view>
    </view>
  </view>
</template>

<script>
import { categories } from '@/data/market.js'
import ConsoleNav from './ConsoleNav.vue'
import ProductImageField from './ProductImageField.vue'
import { productImageUrl } from '@/data/api.js'
import { consoleRequest, confirmAction, panelRequests, formatTime, uploadProductImage } from './requests.js'

const blank = () => ({ name: '', spec: '', category: 'game', brand: '', tag: '', image: '', description: '', details: [] })
const path = item => '/products/' + item._id
export default {
  components: { ConsoleNav, ProductImageField },
  emits: ['select', 'expired'],
  mixins: [panelRequests],
  props: { actor: { type: Object, required: true }, trash: Boolean },
  data: () => ({
    rows: [], menuId: null, mode: '', target: null, form: blank(), amount: '', pendingReceipt: null, history: [], categories,
    statuses: { draft: '草稿', listed: '已上架', unlisted: '已下架' },
    actions: { create: '新增', edit: '编辑', receive: '入库', lock: '锁定', release: '释放', ship: '发货出库', return: '退货入库', delete: '删除', restore: '恢复', listed: '上架', unlisted: '下架', price: '定价' },
    nextBlockKey: 0,
    titles: { create: '新增商品', edit: '编辑商品', receive: '登记入库', price: '设置售价', history: '操作记录' }
  }),
  computed: {
    editing() { return this.mode === 'create' || this.mode === 'edit' },
    groups() {
      const sections = categories.map(({ id, name }) => ({ id, name, items: [] }))
      const other = { id: 'other', name: '未分类', items: [] }
      for (const item of this.rows) {
        const section = sections.find(group => group.id === item.category) || other
        section.items.push(item)
      }
      return [...sections, other].filter(group => group.items.length)
    },
    categoryIndex() { return categories.findIndex(c => c.id === this.form.category) },
    receiptKey() { return 'mall.receipt.' + this.actor.id + '.' + this.target?._id }
  },
  mounted() {
    // #ifdef H5
    this.$el.addEventListener('focusout', this.leaveActions)
    // #endif
    this.refresh()
  },
  // #ifdef H5
  beforeUnmount() { this.$el.removeEventListener('focusout', this.leaveActions) },
  // #endif
  methods: {
    productImageUrl, formatTime,
    dismissMenu(restoreFocus = false) {
      if (this.menuId == null) return
      // #ifdef H5
      if (restoreFocus) document.getElementById('more-' + this.menuId)?.focus()
      // #endif
      this.menuId = null
    },
    leaveActions(event) {
      // #ifdef H5
      const actions = event.target.closest('.card-actions')
      if (actions && event.relatedTarget && !actions.contains(event.relatedTarget)) this.dismissMenu()
      // #endif
    },
    menuActions(item) {
      const history = { key: 'history', label: '操作记录' }
      if (this.trash) {
        const restore = { key: 'restore', label: '恢复' }
        return this.actor.role === 'admin' ? [restore, history] : [restore]
      }
      const options = [{ key: 'edit', label: '编辑' }, { key: 'receive', label: '入库' }]
      const admin = this.actor.role === 'admin'
      if (admin) options.push({ key: 'price', label: '定价' })
      if (item.status !== 'listed') {
        options.push({ key: 'status', label: '上架', disabled: !(item.price > 0) })
      } else if (admin) {
        options.push({ key: 'status', label: '下架' })
      }
      return [...options, history, { key: 'delete', label: '删除' }]
    },
    chooseAction(action, item) {
      this.dismissMenu(true)
      if (['edit', 'receive', 'price'].includes(action)) this.openForm(action, item)
      else if (action === 'history') this.showHistory(item)
      else this.transition(item, action)
    },
    async load() {
      this.dismissMenu()
      this.loading = true
      this.loadFailed = false
      try { this.rows = await consoleRequest(this.trash ? '/trash' : '/products') }
      catch (e) { this.rows = []; this.loadFailed = true; throw e }
      finally { this.loading = false }
    },
    refresh() { this.run(() => this.load()) },
    close() { this.mode = ''; this.target = null; this.form = blank(); this.pendingReceipt = null; this.message = '' },
    openForm(mode, item = null) {
      this.message = ''
      if (mode === 'edit') {
        this.run(async () => {
          const product = await consoleRequest(path(item))
          this.form = blank()
          for (const key of Object.keys(this.form)) {
            if (key !== 'details') this.form[key] = product[key] ?? this.form[key]
          }
          this.form.details = (product.details || []).map(block => this.newBlock(block))
          this.target = product
          this.mode = 'edit'
        })
        return
      }
      this.mode = mode
      this.target = item
      this.form = blank()
      this.pendingReceipt = mode === 'receive' ? uni.getStorageSync(this.receiptKey) || null : null
      this.amount = String(mode === 'price' ? item.price ?? '' : this.pendingReceipt?.quantity ?? '')
    },
    async finish(text) { this.close(); this.message = text; await this.load() },
    newBlock(block = {}) {
      return { title: '', text: '', image: '', alt: '', ...block, key: ++this.nextBlockKey }
    },
    moveBlock(index, direction) {
      const [block] = this.form.details.splice(index, 1)
      this.form.details.splice(index + direction, 0, block)
    },
    async savedImage(image, label) {
      if (typeof image === 'string') return image
      if (image.savedPath) return image.savedPath
      try {
        image.savedPath = await uploadProductImage(image)
        return image.savedPath
      } catch (error) {
        if (error.statusCode === 401 || error.statusCode === 403) throw error
        const reason = { 400: '图片无法读取，请换一张', 413: '请选择 10 MB、3200 万像素以内的图片', 415: '请选择 JPG、PNG 或 WebP 图片' }
        error.userMessage = label + '上传失败，' + (reason[error.statusCode] || '请检查网络后重试')
        throw error
      }
    },
    save() {
      if (!this.form.name.trim()) { this.message = '请输入商品名称'; return }
      const empty = this.form.details.findIndex(b => !b.title.trim() && !b.text.trim() && !b.image)
      if (empty !== -1) { this.message = '请在第 ' + (empty + 1) + ' 块添加文字或图片，或删除该块'; return }
      this.run(async () => {
        const body = { ...this.form, details: [] }
        body.image = await this.savedImage(this.form.image, '商品主图')
        for (const block of this.form.details) {
          const image = await this.savedImage(block.image, '第 ' + (body.details.length + 1) + ' 块图片')
          body.details.push({ title: block.title, text: block.text, image, alt: image ? block.alt : '' })
        }
        if (this.target) body.expectedRevision = this.target.revision ?? 0
        await consoleRequest(this.target ? path(this.target) : '/products', this.target ? 'PUT' : 'POST', body)
        await this.finish('商品已保存')
      })
    },
    receive() {
      if (!/^[1-9]\d*$/.test(this.amount) || Number(this.amount) > 2147483647) { this.message = '请输入 1 至 2147483647 的整数'; return }
      this.run(async () => {
        if (!this.pendingReceipt) {
          this.pendingReceipt = { quantity: Number(this.amount), requestId: Date.now().toString(36) + '-' + Math.random().toString(36).slice(2) + '-' + Math.random().toString(36).slice(2) }
          uni.setStorageSync(this.receiptKey, this.pendingReceipt)
        }
        try {
          await consoleRequest(path(this.target) + '/receipts', 'POST', this.pendingReceipt)
        } catch (error) {
          // 明确被拒绝后可更正数量；超时或连接中断则保留原请求号。
          if ([400, 409].includes(error.statusCode)) {
            uni.removeStorageSync(this.receiptKey)
            this.pendingReceipt = null
          }
          throw error
        }
        uni.removeStorageSync(this.receiptKey)
        await this.finish('入库已登记')
      })
    },
    savePrice() {
      if (!/^\d+(\.\d{1,2})?$/.test(this.amount) || Number(this.amount) <= 0) { this.message = '请输入大于零且最多两位小数的售价'; return }
      this.run(async () => {
        await consoleRequest(path(this.target) + '/price', 'PUT', { price: Number(this.amount) })
        await this.finish('售价已保存')
      })
    },
    transition(item, action) {
      const label = action === 'status' ? (item.status === 'listed' ? '下架' : '上架') : this.actions[action]
      this.run(async () => {
        if (!await confirmAction(label + '商品', '确认' + label + '“' + item.name + '”吗？' + (action === 'restore' ? '恢复后为已下架。' : ''))) return
        if (action === 'status') await consoleRequest(path(item) + '/status', 'PUT', { status: item.status === 'listed' ? 'unlisted' : 'listed' })
        else if (action === 'restore') await consoleRequest(path(item) + '/restore', 'POST')
        else await consoleRequest(path(item), 'DELETE')
        await this.finish('已' + label)
      })
    },
    showHistory(item) {
      this.run(async () => {
        this.history = (await consoleRequest(path(item) + '/history')).reverse()
        this.target = item
        this.mode = 'history'
      })
    }
  }
}
</script>

<style scoped>
@import '../../styles/market-interior.css';
@import './console.css';
.basics, .block-body { display: grid; grid-template-columns: minmax(220px, 1fr) minmax(0, 2fr); gap: 12px 28px; }
.basics { align-items: start; }
.basics > .image-field { margin-top: 7px; }
.basics :deep(.image-button) { min-height: 182px; flex-direction: column; }
.basics :deep(.preview) { width: 100%; height: 108px; }
.basics :deep(.prompt) { text-align: center; }
.details-editor { margin-top: 24px; padding-top: 20px; border-top: 1px solid #d6cfe0; }
.details-heading, .block-head { display: flex; align-items: center; justify-content: space-between; gap: 12px; }
.details-heading { margin-bottom: 12px; }
.detail-block { margin-bottom: 12px; border: 1px solid #c5b9d1; border-radius: 4px; }
.block-head { padding: 8px 14px; background: #f5f1f9; }
.block-head .name { font-size: 14px; }
.block-actions { gap: 6px; }
.block-actions .secondary { padding: 4px 8px; font-size: 12px; }
.block-actions .secondary[disabled] { color: #817789; border-color: #d8d2df; }
.block-body { padding: 14px; align-items: start; }
.block-body label { margin: 0 0 10px; }
.block-body label:last-child { margin-bottom: 0; }
.block-body .image-field + label { margin-top: 10px; }
.add-block { width: 100%; padding: 10px; border: 1px dashed #9781ad; border-radius: 4px; background: #faf8fd; color: #56368c; font-size: 14px; line-height: 1.5; font-weight: 600; }
@media (max-width: 700px) {
  .basics, .block-body { grid-template-columns: minmax(0, 1fr); }
  .basics :deep(.image-button) { min-height: 98px; flex-direction: row; }
  .basics :deep(.preview) { width: 88px; height: 80px; }
}
.list-actions { gap: 8px; }
.list-actions .market-action { min-height: 36px; padding: 5px 15px; box-shadow: 2px 2px 0 #c6b7da; }
.department + .department { margin-top: 28px; }
.department-heading { display: flex; align-items: center; gap: 14px; margin: 0 0 16px; font: 700 24px/1.4 SavePixel, sans-serif; }
.rule { flex: 1; height: 1px; background: #867693; }
.product-grid { display: grid; grid-template-columns: repeat(4, minmax(0, 1fr)); gap: 20px 16px; }
.product-card { position: relative; min-width: 0; border: 2px solid #373044; border-radius: 5px; background: #fff; box-shadow: 3px 3px 0 #d6cfe0; }
.product-card.expanded { z-index: 2; }
.product-media { position: relative; display: flex; align-items: center; justify-content: center; aspect-ratio: 1.22; background: #fff; border-radius: 3px 3px 0 0; }
.product-photo { display: block; width: 100%; height: 100%; position: absolute; inset: 0; border-radius: inherit; }
.missing-photo { width: 42px; height: 42px; opacity: .48; }
.status-tag { position: absolute; top: 10px; left: 10px; padding: 3px 7px; border: 1px solid #93869f; border-radius: 3px; background: #eeeaf3; color: #50485b; font: 400 13px/1.25 SavePixel, sans-serif; }
.status-tag.listed { border-color: #87a47d; background: #e4f4dd; color: #314e35; }
.status-tag.draft { border-color: #b39a67; background: #fff1cd; color: #694b25; }
.card-actions { position: absolute; top: 8px; right: 8px; }
.more-button { display: flex; align-items: center; justify-content: center; width: 36px; height: 32px; margin: 0; padding: 0; border: 1.5px solid #766780; border-radius: 4px; background: #fff; color: #43344f; font: 700 14px/1 sans-serif; letter-spacing: 1px; }
.expanded .more-button { border-color: #553476; background: #f1eafa; }
.action-list { position: absolute; right: 0; top: calc(100% + 4px); min-width: 112px; padding: 4px; background: #fff; border: 1.5px solid #4b4058; border-radius: 4px; box-shadow: 3px 3px 0 rgba(76,50,99,.2); }
.menu-option { width: 100%; margin: 0; padding: 7px 10px; border-radius: 2px; background: #fff; color: #372e43; text-align: left; font-size: 14px; line-height: 1.35; }
.menu-option.danger { margin-top: 3px; padding-top: 9px; border-top: 1px solid #ded6e7; border-radius: 0; color: #a32d48; }
.menu-option[disabled] { color: #89828f; }
@media (hover:hover) {
  .more-button:hover, .menu-option:not([disabled]):hover { background: #f1eafa; }
}
.product-info { display: grid; grid-template-columns: minmax(0, 1fr) auto; align-items: baseline; gap: 6px 8px; padding: 14px 16px; border-top: 1.5px solid #484050; }
.product-name, .spec { overflow: hidden; white-space: nowrap; text-overflow: ellipsis; }
.product-name { font-size: 18px; font-weight: 700; color: #282236; }
.product-price { color: #6945a3; font: 700 23px/1.1 SavePixel, monospace; }
.product-price.pending { font-size: 14px; }
.product-meta { grid-column: 1 / -1; display: flex; align-items: baseline; gap: 5px; color: #70687c; font-size: 13px; line-height: 1.45; }
.stock { flex: none; }
.spec + .stock::before { content: '·'; padding-right: 5px; }
@media (max-width: 960px) {
  .product-grid { grid-template-columns: repeat(2, minmax(0, 1fr)); }
}
@media (max-width: 650px) {
  .product-grid { gap: 15px 11px; }
  .department + .department { margin-top: 22px; }
  .department-heading { margin-bottom: 10px; font-size: 18px; }
  .product-media { aspect-ratio: 1.18; }
  .product-info { padding: 9px; gap: 5px; }
  .product-name { font-size: 14px; }
  .product-price { font-size: 18px; }
  .product-meta { font-size: 11px; }
  .status-tag { top: 7px; left: 7px; padding: 3px 5px; font-size: 11px; }
  .card-actions { top: 5px; right: 5px; }
  .more-button { width: 32px; }
  .menu-option { padding: 9px 10px; }
}
</style>
