# 潮汐 Tide

面向大学生情绪困扰的自助 CBT 应用。本仓库是**阶段二：可运行骨架**。

设计文档在 [`docs/`](docs/)：需求分析说明书 V4.1、软件系统设计说明书 V1.0（四篇十二章 + 三个附录）。
代码中每个类的注释都标注了对应设计书章节号，可与文档逐节对照。

---

## 一、这个项目在做什么

一句话：**把「CBT 的自助工具」做成真的能每天用的东西**，而不是一个聊天框。

三个决定了整体架构的设计立场：

| 立场 | 具体做法 | 为什么 |
|---|---|---|
| AI 是增强，不是入口 | 首页第一位是「记录」，第二位是「自助索引」，AI 排第三 | 把 AI 放第一位会让用户养成「有事就问 AI」的依赖，而基础查询本来不需要模型 |
| 自助索引优先 | 情绪词 8 条、认知扭曲 10 类、练习入口 6 条全部本地检索，**不调模型、不计配额、断网可用** | 最常问的三个问题答案都是固定的，用模型回答既慢又贵还可能说错 |
| 宁可误报，不可漏报 | 危机识别走「规则引擎 + 模型」双通道，**任一命中即处置** | 漏报的代价不可承受；误报的代价只是一次多余的关心 |

---

## 二、当前完成度

### 已完成

**后端（`backend/`，Spring Boot 3.2.5 + Java 17）**

- 统一响应体、26 个错误码、全局异常四类分流
- JWT 双 Token（Access 2h 内存 + Refresh 7d HttpOnly Cookie）、令牌黑名单
- 请求链路四层拦截：TraceId Filter → AuthInterceptor → 业务校验 → Bean Validation
- `ThreadLocal` 身份上下文，`afterCompletion` 强制清理
- **AI 网关**：接口 + 两套实现（云端 API / 本地 Ollama），`@ConditionalOnProperty` 切换
- **配额双层窗口**：Lua 脚本原子「判断 + 递增」，日 60/200 + 小时 30/60
- **危机识别规则引擎**：LEVEL1 / LEVEL2 关键词，返回 0/1/2
- **自助索引**：启动期装载进内存，运行期零 IO
- 心情记录完整四层（Controller → Service → Mapper → XML）
- **AI 对话链路**：危机短接 → 扣配额 → 拼上下文 → 调模型 → 落库
- 数据库脚本：46 张表 + 种子数据（10 类扭曲、5 个量表、4 套餐、4 主题）

**前端（`frontend/`，Vue 3.5 + TypeScript + Element Plus）**

- 13 个页面全部完成：登录、注册、今日、记录、日历、练习、自助索引、测评、AI 对话、安全计划、外观、我的、404
- 五层架构：视图 → 状态（Pinia）→ 组合式 → 接口 → 工具，视图层不直接发请求
- 主题运行时换肤：只改 `:root` 上的 CSS 变量，四套预设 + 明暗 + 5 档字号
- 呼吸练习计时器可真实使用（基于时间戳差值，不受后台标签页节流影响）
- `npm run build` 通过，类型检查 0 错误

### 骨架阶段未实现（下一阶段）

- 测评、会员、订单、家长监护、管理端的后端控制器
- 心情色彩混合算法（FR-10，Lab 空间插值 + ΔE 色名匹配）
- 周报生成、知识库 RAG 检索
- 前端部分页面使用本地状态，未接后端（安全计划、练习记录）

---

## 三、怎么跑起来

### 前置条件

| 依赖 | 版本 | 说明 |
|---|---|---|
| JDK | 17+ | Spring Boot 3.x 最低要求 |
| Maven | 3.8+ | |
| Node.js | 18+ | |
| MySQL | 8.0+ | **本机实际端口是 3308，不是 3306** |
| Redis | 6+ | 配额与令牌黑名单依赖它，缺了登录后 AI 接口会 500 |

### 1. 数据库

```bash
# 建库（字符集必须是 utf8mb4，否则 emoji 会写入失败）
mysql -u root -p -e "CREATE DATABASE IF NOT EXISTS tide DEFAULT CHARSET utf8mb4 COLLATE utf8mb4_0900_ai_ci;"

# 建表
mysql -u root -p tide < backend/src/main/resources/db/migration/V1__init.sql
# 种子数据
mysql -u root -p tide < backend/src/main/resources/db/migration/V2__seed.sql
```

> **关于数据库密码**：本仓库不含任何真实凭据。请通过环境变量 `DB_PASSWORD` 传入，
> 或复制 `.env.example` 为 `.env` 后填写。
> 如果 `DB_PORT` 与实际不符，先确认监听端口：`netstat -ano | findstr :3308`。

### 2. 后端

```bash
cd backend

# 填环境变量（至少 JWT_SECRET 与 DB_PASSWORD）
export JWT_SECRET="$(openssl rand -base64 48)"
export DB_PASSWORD="你的密码"

mvn spring-boot:run
# 启动后 http://127.0.0.1:8080
```

启动日志中应出现：

```
自助索引装载完成，共 24 条（不调模型、不计配额）
```

### 3. 前端

```bash
cd frontend
npm install
npm run dev
# http://127.0.0.1:5173
```

开发期 `/api` 由 Vite 代理到 `127.0.0.1:8080`，不需要单独配跨域。

### 4. AI 网关选型

```bash
# 方案 A：云端 API（需要 key）
export LLM_PROVIDER=cloud
export LLM_API_KEY="sk-ant-..."

# 方案 B：本地 Ollama，不需要 key、不产生费用
export LLM_PROVIDER=local
export LLM_LOCAL_URL=http://127.0.0.1:11434
ollama pull qwen2.5:7b
```

两套实现共用一个 `AiChatService` 接口，业务代码不知道用的是哪一个。
**换厂商时只需要新增一个实现类**，超时、重试、熔断、配额都不在实现里。

---

## 四、几个容易被问到的设计决定

### 为什么配额要先扣再调用

失败请求同样消耗厂商侧资源。如果成功后才扣，用户可以拿失败请求免费刷。
代价是「已经扣了但请求超时」时需要退还——所以 `QuotaService.refund()` 存在，
且只在明确未产出的分支调用。

### 为什么危机判定在扣配额之前

处于危机状态的人最需要立刻看到求助电话。如果这时先因配额用尽被拒绝，
就会出现「最需要帮助的人被系统挡住」——这是不可接受的失败模式。
这一条不做例外，代价是危机请求不计成本。

### 为什么熔断必须在重试之外

顺序是 **审计 → 熔断 → 重试 → 实现类**。
如果重试在外、熔断在内，故障期每个请求会放大成 3 次调用，把上游彻底压死。
熔断器统计的必须是「用户请求」而非「HTTP 尝试」。

### 为什么刷新 Token 放 Cookie，Access Token 不落 localStorage

localStorage 可被任意 JS 读取，一次 XSS 就能拿走长期凭据。
Access Token 存内存（刷新页面即丢，靠 Refresh 静默续期），Refresh 放 HttpOnly Cookie
（JS 读不到，只能随请求自动发送）。

### 为什么换肤只改变量

改 `:root` 上的几个 CSS 属性，浏览器只重算用到这些变量的样式，
不重建组件树、不加载新样式表。主题数量增加时首屏体积不变。
代价是无法做「同一屏两种主题」，本项目不需要。

---

## 五、目录结构

```
tide-cbt/
├── backend/
│   ├── pom.xml
│   └── src/main/
│       ├── java/com/tide/
│       │   ├── common/          统一响应、错误码、异常、JWT、身份上下文
│       │   ├── config/          Web 配置、Bean 配置
│       │   ├── gateway/         ai（网关接口+两实现）、quota（配额）
│       │   ├── module/          auth / ai / record / exercise / safety / membership
│       │   └── web/             filter / interceptor / handler
│       └── resources/
│           ├── application.yml
│           ├── db/migration/    V1__init.sql（46 表）、V2__seed.sql
│           └── mapper/          MyBatis XML
├── frontend/
│   └── src/
│       ├── api/                 request.ts（拦截器）+ index.ts（接口契约）
│       ├── stores/              auth / theme / quota
│       ├── router/
│       ├── theme/tokens.css     CSS 变量与 Element Plus 映射
│       ├── components/layout/
│       └── views/               13 个页面
├── docs/                        需求书、设计书
└── .env.example
```

---

## 六、重要提示

**这是一个自助工具，不是医疗服务。** 它不能诊断、不能开药、不能替代心理咨询。

如果你或你身边的人正处于危机中，请拨打 **400-161-9995**（全国 24 小时心理援助热线）
或 **120**。应用内的危机识别只是兜底，不构成任何安全保证。
