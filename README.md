# 存档商店

[开发笔记 · 下单重试、库存和付款时序](https://katorinfun.com/articles/4)　[全部项目](https://katorinfun.com/projects)

2026 年的个人电商项目。用 uni-app 开发用户端和员工控制台，Spring Boot 负责订单、支付状态和库存，Python 服务把商品搜索接口提供给 DeepSeek。按个人估计，约 90% 的代码由 AI 生成。

这个版本适合在本机演示。已把导购组件合入商城首页，用 8 件虚构商品替代原始商品库，移除了本地配置、上传文件和课程资料。支付使用开发环境的模拟收银台，支付宝沙箱正在另行接入，公开版不含该适配器，也不进行真实收款。注册页会直接回填测试验证码，没有接入短信服务。

## 建议从这四处读起

| 场景 | 处理方式 | 代码 |
| --- | --- | --- |
| 用户下单后网络超时 | 先按买家和请求号查订单，核对内容摘要。一致时返回原订单，避免购物袋已扣减导致重试失败。在事务内拿到账号锁后再次检查。 | [Checkout.java](backend/src/main/java/com/lwyatt/backend/order/Checkout.java) |
| 同一订单购买多种商品 | 按商品 ID 顺序加行锁，在 MySQL 事务中检查报价、锁定库存、记录流水并更新购物袋。 | [Checkout.java](backend/src/main/java/com/lwyatt/backend/order/Checkout.java) |
| 付款和超时消息同时到达 | 本地消息表与订单一起提交。RabbitMQ 触发状态核查，支付结果以收银台记录的付款时间为准，迟付转退款。 | [消息投递](backend/src/main/java/com/lwyatt/backend/messaging) 和 [订单状态](backend/src/main/java/com/lwyatt/backend/service/OrderLifecycle.java) |
| “300 元以内有哪些键盘？” | FastAPI 接收问题，模型调用商品搜索工具。服务端检查工具名、价格和排序条件，把结果按调用 ID 返回。一次问题最多 5 轮工具调用。 | [对话流程](agent/services/conversation.py) 和 [查询工具](agent/services/product_tools.py) |

商品图文存入 MongoDB，交易数据存入 MySQL。Redis 保存会话并缓存商品详情、排行榜。排行榜按在售商品的种类数统计，销量没有参与排序。

## 本地启动

以下步骤使用独立的空白测试环境。后端启动时会执行建表和迁移，避免连接已有业务库。示例命令适用于 macOS 和 Linux。

### 1. 准备数据

- JDK 27，Maven Wrapper，MySQL 8，MongoDB 与 mongosh。
- Redis 需要支持 `BLESS SET ... NO-EVICT`。开发机使用 Redis 8.12，登录时通过 [ProtectedSessionIdResolver](backend/src/main/java/com/lwyatt/backend/config/ProtectedSessionIdResolver.java) 保护会话键。
- RabbitMQ 4.x。测试用户需要有在专用虚拟主机上创建 quorum 队列、绑定、发布和消费的权限。
- HBuilderX（Vue 3 版 uni-app）。可选的智能导购另需 Python 3.13 和 DeepSeek API 密钥。

在 MySQL 创建空白数据库 `mall_demo`，为开发账号授予该库的建表和读写权限。MongoDB 默认使用同名库，启动后端前在仓库根目录执行一次：

```sh
mongosh "mongodb://127.0.0.1:27017/mall_demo" --file resources/seed.js
```

### 2. 启动交易后端

```sh
cd backend
cp .env.example .env
```

填写本机 MySQL、RabbitMQ 账号密码，必要时调整其他连接参数。以下命令会在当前 shell 中加载本地配置，带特殊字符的值要用单引号包住。仅加载自己编写的配置。

```sh
set -a
. ./.env
set +a
MALL_INVENTORY_MIGRATE=true ./mvnw spring-boot:run
```

首次启动将 MongoDB 中的示例价格和库存导入 MySQL。出现成功启动日志后，按 Ctrl+C 停止。保持 SQL 库存模式，使用同一终端重新启动并开启测试下单：

```sh
MALL_ORDERS_ENABLED=true ./mvnw spring-boot:run
```

访问 <http://127.0.0.1:8080/api/products> 应能看到商品列表。SQL 库存迁移后，新增商品应使用控制台，不能只修改 MongoDB。

### 3. 打开用户端

用 HBuilderX 打开 `frontend/`，运行到浏览器。H5 代理将 `/api`、`/media/products` 转发给本机 8080 端口，将 `/chat` 转发到 8000。用虚构信息注册测试账号，保存收货地址，从购物袋进入结算，在测试收银台完成付款。若要演示超时关单，可在启动后端时另设 `MALL_ORDERS_PAYMENT_WINDOW=PT1M`。

### 4. 启动可选的 AI 导购

从仓库根目录新开终端执行：

```sh
cd agent
python3 -m venv .venv
. .venv/bin/activate
python -m pip install -r requirements.txt
python -m unittest test_search
cp .env.example .env
```

离线测试用模拟数据验证筛选、参数校验及工具返回值，无需调用模型。将自有密钥填入 `agent/.env` 的 `DEEPSEEK_API_KEY`，按账号可用模型设置 `DEEPSEEK_MODEL`，运行 `python main.py`。打开首页的“AI 导购”，用示例问题搜索键盘。

导购会向模型服务发送本次提问、页面内最近 5 轮成功问答以及相关商品查询结果，可能产生费用。请勿输入联系方式、订单信息或密钥。只在本地环境运行测试服务。

## 文件与素材

- `backend/src/main/resources/` 包含建表脚本，`resources/seed.js` 只提供虚构商品。
- `frontend/static/market/fonts/` 保留了 Fusion Pixel 的 [OFL 许可](frontend/static/market/fonts/OFL.txt) 和原附带的第三方字体声明。
- 本地配置、密钥、数据库快照、原始商品照片和课程报告均未打包。
- Maven Wrapper 启动脚本遵循 [Apache License 2.0](backend/.mvn/wrapper/LICENSE.txt)。
