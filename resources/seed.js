// 仅向专用、空白的 mall_demo 写入虚构商品。首次启动后端前执行一次。
const demo = db.getSiblingDB("mall_demo")
if (demo.products.findOne()) {
    throw new Error("mall_demo.products 已有数据，未写入示例商品。")
}
const rows = [
  ["gear", "山雀 68 键机械键盘", "山雀", "有线 · 68 键", 219, 8],
  ["gear", "灯塔双模机械键盘", "灯塔", "蓝牙 / 有线 · 87 键", 289, 6],
  ["gear", "灯塔数字小键盘", "灯塔", "有线 · 21 键", 79, 12],
  ["gear", "山雀全尺寸机械键盘", "山雀", "三模 · 104 键", 389, 2],
  ["merch", "像素夜航徽章", "夜航", "金属 · 40 mm", 18, 20],
  ["game", "云朵邮局游戏卡带", "山雀", "解谜 · 单人", 168, 5],
  ["figure", "轨道机器人模型", "夜航", "可动 · 12 cm", 139, 3],
  ["gear", "灯塔游戏手柄", "灯塔", "蓝牙 · 双震动", 149, 1]
]
demo.products.insertMany(rows.map(([category, name, brand, spec, price, stock]) => ({
    name, category, brand, spec, price, stock, status: "listed", deletedAt: null,
    image: "/media/products/" + category + ".svg",
    description: brand + " / " + spec,
    details: [{title: "规格", text: spec}], tag: "样品", createdAt: new Date()
})))
print("已写入 " + rows.length + " 件虚构商品。")
