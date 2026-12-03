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
- **存储层条件装配**：配额与令牌黑名单各抽出接口，Redis / 内存两套实现，`CACHE_STORE` 切换
- **危机识别规则引擎**：LEVEL1 / LEVEL2 关键词，返回 0/1/2
- **自助索引**：启动期装载进内存，运行期零 IO
- 心情记录完整四层（Controller → Service → Mapper → XML），已对齐 FR-09 四维模型
- **AI 对话链路**：危机短接 → 扣配额 → 拼上下文 → 调模型 → 落库
- 数据库脚本：46 张表 + 种子数据（10 类扭曲、5 个量表、4 套餐、4 主题）+ V3 情绪字典

**前端（`frontend/`，Vue 3.5 + TypeScript + Element Plus）**

- 13 个页面全部完成：登录、注册、今日、记录、日历、练习、自助索引、测评、AI 对话、安全计划、外观、我的、404
- 五层架构：视图 → 状态（Pinia）→ 组合式 → 接口 → 工具，视图层不直接发请求
- 主题运行时换肤：只改 `:root` 上的 CSS 变量，四套预设 + 明暗 + 5 档字号
- 呼吸练习计时器可真实使用（基于时间戳差值，不受后台标签页节流影响）
- 记录页按 FR-09 改为「大类 → 细分词 → 强度 → 备注 + 时段」四步录入
- `npm run build` 通过，类型检查 0 错误

---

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
| Redis | 6+ | **可选**。没有 Redis 时用 `CACHE_STORE=memory` 启动，功能可用但有已知缺陷，见下方说明 |

> **关于 Redis**：配额计数与令牌黑名单需要一份共享存储，默认用 Redis。
> 本机若没装 Redis，设 `CACHE_STORE=memory` 会切到内存实现，服务能正常跑，但要清楚代价：
> - 配额**多实例不共享计数**（两个实例各自算 60 次），**重启清零**；
> - 令牌黑名单**重启即丢**，已登出的令牌会重新生效，直到自然过期（最长 2 小时）。
>
> 两种实现都会在启动时打一条 WARN 日志明确提示。**生产必须用 redis**。
>
> **健康检查会自动跟随这个开关**：`CACHE_STORE=memory` 时不再探测 Redis，
> `/actuator/health` 返回 `UP`。原因是没有 Redis 还硬去探测必然是 DOWN，
> 而一个恒为红灯的健康端点会让运维习惯性忽略告警，真正故障时同样被忽略。
> 实现见 `CacheStoreHealthPostProcessor`，用户在配置里显式写过
> `management.health.redis.enabled` 时以用户的为准。

### 1. 数据库

```bash
# 三个脚本按顺序执行。V1 里已有 CREATE DATABASE IF NOT EXISTS，不必单独建库
mysql -u root -p -P 3308 --default-character-set=utf8mb4 < backend/src/main/resources/db/migration/V1__init.sql
mysql -u root -p -P 3308 --default-character-set=utf8mb4 < backend/src/main/resources/db/migration/V2__seed.sql
mysql -u root -p -P 3308 --default-character-set=utf8mb4 < backend/src/main/resources/db/migration/V3__mood_fr09.sql
```

**三个脚本的分工**：

| 脚本 | 内容 |
|---|---|
| `V1__init.sql` | 46 张表的基础结构 |
| `V2__seed.sql` | 种子数据：10 条认知扭曲、4 个会员套餐、4 套主题、5 个量表、8 项权益 |
| `V3__mood_fr09.sql` | 心情记录改为 FR-09 的四维模型：新增情绪字典表、拆掉「一天一条」唯一键 |

**两个容易踩的坑**：

1. **必须加 `--default-character-set=utf8mb4`**。不加时 mysql 客户端按连接默认字符集
   （常见 gbk 或 latin1）解读脚本里的 UTF-8 中文，中文字节被放大 2~3 倍，
   报 `ERROR 1406 Data too long for column 'definition'`。
   这与「字段真的太短」是两回事——`VARCHAR(512)` 装 20 个汉字绰绰有余。
   脚本内部也写了 `SET NAMES utf8mb4` 兜底，但命令行参数更可靠。

2. **V3 不要改回 V1**。V1 已被执行过，改它只会让「新环境正确、老环境错误」，
   而差异要到运行期才暴露。迁移脚本的价值就是让已存在的库也能升上来。

> **关于数据库密码**：本仓库不含任何真实凭据。请通过环境变量 `DB_PASSWORD` 传入，
> 或复制 `.env.example` 为 `.env` 后填写。
> 如果 `DB_PORT` 与实际不符，先确认监听端口：`netstat -ano | findstr :3308`。

### 2. 后端

```bash
cd backend

# 填环境变量（至少 JWT_SECRET 与 DB_PASSWORD）
export JWT_SECRET="$(openssl rand -base64 48)"
export DB_PASSWORD="你的密码"

# 本机没有 Redis 时加这一行
export CACHE_STORE=memory

mvn spring-boot:run
# 启动后 http://127.0.0.1:8080
```

启动日志中应出现：

```
自助索引装载完成，共 24 条（不调模型、不计配额）
```

若用了内存实现，还会有这两条（内容是提醒，不是错误）：

```
WARN  c.t.w.i.MemoryTokenBlacklist - 令牌黑名单使用内存实现：重启后已登出的令牌会重新生效（最长 2 小时）
WARN  c.t.gateway.quota.MemoryQuotaStore - 配额存储使用内存实现：多实例不共享计数、重启清零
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

### 心情记录为什么是四维模型

FR-09 的字段比常见的「打个分」多，有必要说清每个维度各自解决什么问题。

| 字段 | 取值范围 | 解决什么问题 |
|---|---|---|
| `emotion_id` | 8 个大类 | 「大致朝哪个方向」——愉快 / 平静 / 低落 / 烦躁 / 焦虑 / 疲惫 / 愤怒 / 羞耻 |
| `emotion_word` | 每类 6~7 个细分词，也允许自定义 | 「具体是哪种」——焦虑下面是「心慌」还是「想逃避」 |
| `intensity` | 0~100 | 「有多强烈」。与好坏无关：同样是焦虑，轻微分心是 30，坐立难安是 80 |
| `note` | ≤1000 字 | 自由补充，不做内容校验 |
| `slot` | MORNING / NOON / EVENING / DAY | 同一天可以记多条，这个字段负责区分 |

**三个取舍值得记录：**

1. **`emotion_word` 存文本而不是存 id**。细分词是用户的自我描述，字典只负责「给候选」，
   不是唯一事实来源。存文本的好处是字典删词后历史记录不会失去内容；
   代价是无法按细分词做严格统计——但这个场景本来就不需要，统计看的是大类。

2. **唯一键从「一天一条」改成 `(user_id, record_date, slot, deleted)`**。
   FR-09 要求一天可多条，早上记过不该阻止晚上再记。引入 `slot` 后同一天不同时段各自独立。
   保留 `deleted` 是必要的：软删除后同一时段要能再建一条，否则删除后重建会撞唯一键。

3. **`mood_score` 保留但降级为派生值**。它原本是用户直接选的 1~10 分，
   现在由大类折算（如「焦虑」→ 3），只服务日历着色与旧趋势图。
   前端不再展示也不再提交它，新代码读 `emotion_id`。

**`valence` / `arousal` 是什么**：情绪字典上的两个 1~5 坐标，对应 Yale Mood Meter 的
横轴（效价：多愉快）与纵轴（唤醒度：多激动）。它们**不在页面上展示给用户**，
是给后续 FR-10「情绪色彩混合」用的原料——两种情绪混合时要知道各自在二维平面上的位置，
才能算出混合色。若只存名字，颜色就得靠硬编码映射表，加一个新词就要改代码。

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
│           ├── db/migration/    V1__init.sql（46 表）、V2__seed.sql、V3__mood_fr09.sql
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

## 六、仓库地址

两个平台同步，内容一致：

| 平台 | 地址 |
|---|---|
| GitHub（主要） | https://github.com/hzx100697-bit/tide |
| Gitee（国内镜像） | https://gitee.com/heup_1_0/tide |

推送方式：

```bash
# GitHub。本机 git 走 HTTPS 到 github 会超时，需清空代理变量
https_proxy= http_proxy= HTTPS_PROXY= HTTP_PROXY= git push origin main

# Gitee 走 SSH，不需要额外配置
git push gitee main
```

> 若 `git push` 到 GitHub 持续失败，可用 `scripts/push_via_api.py` 走 Git Data API 提交，
> 它绕开 git 的 HTTPS 栈，只依赖 `gh api` 的连通性。

---

## 七、已知限制（未实现，不假装已做）

诚实列出来，避免被误认为已满足：

| 项 | 现状 | 说明 |
|---|---|---|
| 短信真实发送 | **未接入** | 当前是 `LoggingSmsSender`：验证码真生成、真存库、真校验有效期与频控，但不调用任何服务商，只打印到日志并回显给前端（`tide.sms.echo-code=true`）。**生产必须接真实通道并关闭回显**，否则验证码会泄露 |
| 敏感词过滤 | **未实现** | FR-03 要求用户名不含敏感词。这需要词库且需持续更新，属于运营资产，不适合硬编码 |
| 完整弱密码库 | **仅内置 18 个** | FR-03 点名了 `12345678`、`password`，已覆盖并扩充到常见变体。完整字典（百万级）会让仓库膨胀几十 MB，生产应换接口查询或布隆过滤器 |
| 登录失败锁定 | **未实现** | FR-01 要求连续 5 次失败锁定 15 分钟，当前无失败计数 |
| 单 IP 验证码上限 | **仅按号码限制** | FR-03 要求「单 IP 每日 20 条」，当前按手机号每日 10 条。按 IP 需要取真实客户端地址，反向代理后还要信任 `X-Forwarded-For`，配置错了反而能绕过 |
| 图形验证码 | **未实现** | 需求书未要求，但生产环境建议在发短信前加一道，防脚本刷短信费 |

---

## 八、重要提示

**这是一个自助工具，不是医疗服务。** 它不能诊断、不能开药、不能替代心理咨询。

如果你或你身边的人正处于危机中，请拨打 **400-161-9995**（全国 24 小时心理援助热线）
或 **120**。应用内的危机识别只是兜底，不构成任何安全保证。
