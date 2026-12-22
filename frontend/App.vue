<script>
export default {}
</script>

<style>
/* 标题和品牌字使用像素字体，正文沿用系统字体。 */
@font-face {
  font-family: SavePixel;
  src: url('/static/market/fonts/fusion-pixel.woff2') format('woff2');
  font-weight: 400;
  font-display: swap;
}
page {
  background: #f8f7fc;
  color: #29263d;
  font-family: -apple-system, BlinkMacSystemFont, 'PingFang SC', 'Microsoft YaHei', sans-serif;
}
view, navigator, button, input { box-sizing: border-box; }
/* #ifdef H5 */
a:where(.shop-link) { display: block; box-sizing: border-box; color: inherit; text-decoration: none; }
/* #endif */
button { margin: 0; }
button::after { border: 0; }
button:focus-visible, navigator:focus-visible, a:focus-visible, input:focus-visible {
  outline: 3px solid #8554ee;
  outline-offset: 3px;
}
/* 首页、内页和页头共用内容宽度，在平板和手机上逐级缩小侧边留白。 */
.sp-shell { width: calc(100% - 88px); max-width: 1280px; margin: 0 auto; }
@media (max-width: 960px) { .sp-shell { width: calc(100% - 48px); } }
@media (max-width: 650px) { .sp-shell { width: calc(100% - 32px); } }
</style>
