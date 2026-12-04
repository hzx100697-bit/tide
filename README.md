# 潮汐 Tide

面向大学生情绪困扰的自助 CBT 应用。**需求书 4.1 节的 69 项功能已全部实现并逐项验证通过**
（181 项断言、0 失败，见 [`docs/FR-69-覆盖核对表.md`](docs/FR-69-覆盖核对表.md)）。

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

**需求书 4.1 节的 69 项功能（FR-01 ~ FR-69）全部实现并逐项验证通过。**

验证方式是可复现的：`scripts/smoke69.py` 对着运行中的服务发真实 HTTP 请求，
按需求书的 12 个模块编号组织 **181 项断言**，结果 **0 失败、0 跳过**。
逐项明细（每项 FR 对应哪些断言、断言了什么行为）见
[`docs/FR-69-覆盖核对表.md`](docs/FR-69-覆盖核对表.md)，该文件由执行结果生成，不是手写清单。

| 模块 | FR | 数量 | 断言数 |
|---|---|---|---|
| 一、账号与身份 | FR-01~FR-08 | 8 | 21 |
| 二、记录板块 | FR-09~FR-18 | 10 | 25 |
| 三、CBT 核心练习 | FR-19~FR-23、FR-69 | 6 | 20 |
| 四、测评板块 | FR-24~FR-32 | 9 | 17 |
| 五、AI 智能辅助 | FR-33~FR-36 | 4 | 9 |
| 六、安全与危机干预 | FR-37~FR-39 | 3 | 4 |
| 七、回顾与成长 | FR-40~FR-42 | 3 | 5 |
| 八、个人中心 | FR-50~FR-52、FR-57~FR-59 | 6 | 19 |
| 九、主题与个性化 | FR-60~FR-64 | 5 | 14 |
| 十、会员服务 | FR-49、FR-65~FR-68 | 5 | 15 |
| 十一、未成年监护 | FR-43~FR-45、FR-53~FR-56 | 7 | 16 |
| 十二、系统管理 | FR-46~FR-48 | 3 | 16 |

**规模**：后端 158 个 Java 文件 / 20 个控制器 / 54 张表 / 13 个迁移脚本；
前端 28 个页面（含 404 与两个公开页）。

**后端（`backend/`，Spring Boot 3.2.5 + Java 17）**

- 统一响应体、21 个错误码、全局异常分流：客户端错误一律 400/404/405/413/415，不冒充 500
- JWT 双 Token（Access 2h 内存 + Refresh 7d HttpOnly Cookie）+ 令牌黑名单；
  改密/找回密码后按 `iatMs`（毫秒精度）作废旧令牌
- 请求链路四层拦截：TraceId Filter → AuthInterceptor → 业务校验 → Bean Validation
- **AI 网关**：接口 + 两套实现（云端 API / 本地 Ollama），`@ConditionalOnProperty` 切换
- **配额双层窗口**：Lua 脚本原子「判断 + 递增」，日 60/200 + 小时 30/60
- **存储层条件装配**：配额与令牌黑名单各抽出接口，Redis / 内存两套实现，`CACHE_STORE` 切换
- **危机识别规则引擎**：LEVEL1 / LEVEL2 关键词，命中即短接，先于配额判断
- **自助索引 / 知识库**：启动期装载进内存，运行期零 IO；知识库支持词频检索 + 向量检索降级
- **测评引擎**：5 个量表（PHQ-9、GAD-7、PSS、MBTI 简化、霍兰德简化）计分与等级判定配置化
- **会员与支付**：订单幂等（同一单重复支付不延长 `endAt`）、学生认证查重（`APPROVED` + `PENDING`）
- **未成年监护**：时长配额、内容过滤、家长概览（只有统计，无任何正文）
- **管理端**：审计日志、知识库维护、提示词配置、脱敏视图
- 定时任务：睡眠提醒、周报生成（`@Scheduled`）
- 数据库脚本：54 张表（V1 建 46 张，V3/V9 补 8 张）+ 种子数据（10 类扭曲、7 个量表、4 套餐、18 套主题、42 张壁纸、知识库条目）

**前端（`frontend/`，Vue 3.5 + TypeScript + Element Plus）**

- 28 个页面全部完成，主栏 8 项 + 「更多」四组折叠菜单，路由含角色门禁（`meta.role`）
- 五层架构：视图 → 状态（Pinia）→ 组合式 → 接口 → 工具，视图层不直接发请求
- 主题运行时换肤：只改 `:root` 上的 CSS 变量，18 套预设 + 明暗 + 5 档字号 + 壁纸
- **断网可用**：SOS 页号码内置、4-7-8 呼吸走本地定时器、紧急联系人存 localStorage
- 心情色彩混合（FR-10）在浏览器侧完成 Lab 空间插值 + ΔE 色名匹配
- 富文本日记 / 思维记录：TipTap，图片压缩后上传，附件按文件头嗅探校验真实类型
- 呼吸练习计时器基于时间戳差值，不受后台标签页节流影响
- `npm run build` 与 `vue-tsc --noEmit` 均通过，类型检查 0 错误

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
# 13 个脚本必须按文件名顺序执行。V1 里已有 CREATE DATABASE IF NOT EXISTS，不必单独建库
for f in backend/src/main/resources/db/migration/V*.sql; do
  echo ">> $f"
  mysql -u root -p -P 3308 --default-character-set=utf8mb4 < "$f" || break
done
```

**脚本分工**：

| 脚本 | 内容 |
|---|---|
| `V1__init.sql` | 46 张表的基础结构 |
| `V2__seed.sql` | 种子数据：10 条认知扭曲、4 个会员套餐、4 套主题、5 个量表、8 项权益 |
| `V3__mood_fr09.sql` | 心情记录改为 FR-09 的四维模型：新增情绪字典表、拆掉「一天一条」唯一键 |
| `V4__mood_color_fr10.sql` | FR-10：`mood_color` 增加自动色名与混合结果字段 |
| `V5__cbt_fr19_fr20.sql` | FR-19 七栏思维记录字段补齐；FR-20/21 扭曲词典对齐需求书 |
| `V6__scale_items_mental.sql` | FR-24~FR-26、FR-29/30：情绪与压力类量表题目 |
| `V7__scale_items_personality.sql` | FR-27/28：人格与职业类量表题目（MBTI 用自编题，规避版权） |
| `V8__diary_fr13.sql` | FR-13：DIY 日记编辑器字段（富文本、表情、模板） |
| `V9__all_fr_gap.sql` | 补齐 69 项所需结构：新增 7 张表，其余复用 V1 |
| `V10__guardian_consent.sql` | FR-07 监护人单独同意：一次性确认令牌 |
| `V11__attachment_owner.sql` | FR-14：附件可挂在日记与思维记录上，语音加时长 |
| `V12__knowledge_seed.sql` | FR-34/46/47：知识库条目与提示词种子 |
| `V13__theme_wallpaper_seed.sql` | FR-60/62：18 套分组主题 + 42 张壁纸（CSS 渐变，不是图片文件） |

**两个容易踩的坑**：

1. **必须加 `--default-character-set=utf8mb4`**。不加时 mysql 客户端按连接默认字符集
   （常见 gbk 或 latin1）解读脚本里的 UTF-8 中文，中文字节被放大 2~3 倍，
   报 `ERROR 1406 Data too long for column 'definition'`。
   这与「字段真的太短」是两回事——`VARCHAR(512)` 装 20 个汉字绰绰有余。
   脚本内部也写了 `SET NAMES utf8mb4` 兜底，但命令行参数更可靠。

2. **已执行过的脚本不要改回去**。迁移脚本的价值是让已存在的库也能升上来，
   改历史脚本只会造成「新环境正确、老环境错误」，且差异要到运行期才暴露。
   缺什么就加一个新编号的脚本。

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

**后端不在 8080 时**（本机 8080 常被别的项目占着），用环境变量改代理目标，不要改代码：

```bash
API_TARGET=http://127.0.0.1:8081 npm run dev
```

代理地址写死在 `vite.config.ts` 里的后果是「为了本机跑通改了一行，然后连这行一起提交」，
下次换机器又得改回来。`API_TARGET` 不设时仍是 8080，与默认配置一致。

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

### 5. 验证（69 项全量冒烟）

```bash
# 1) 后端打成 jar 再跑，不要用 mvn spring-boot:run
#    spring-boot:run 会在运行中重写 target/classes，正在跑的 JVM 读到时抛 ClassNotFoundException
cd backend && mvn clean package -DskipTests
java -jar target/tide-backend-1.0.0-SNAPSHOT.jar --server.port=8081

# 2) 需要一个模型可用。没有真 Ollama 时用兼容桩（暴露 /api/chat、/api/embeddings、/api/tags）
python scripts/ollama_stub.py 11434

# 3) 另一终端跑冒烟
python scripts/smoke69.py 8081
```

预期末尾：

```
69 项 FR 全覆盖：181 项断言，0 失败，0 跳过
```

脚本会自动建临时账号、上传临时附件、临时提权到管理端跑完 FR-46~FR-48 后撤销提权，
不污染既有数据。执行结果整理为 [`docs/FR-69-覆盖核对表.md`](docs/FR-69-覆盖核对表.md)。

**两点复现注意**：

- **端口用 8081 而不是 8080**。8080 常被本机其他项目占着，
  脚本打到的是别人的服务，报错会非常难懂。
- **别连续跑两次而不重启后端**。短信验证码限流是内存计数（手机号 60 秒/次、
  单 IP 每日 20 条），第二遍会被限流挡住；重启后端即清零。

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
│       ├── java/com/tide/        （158 个类）
│       │   ├── common/          统一响应、错误码、异常、JWT、身份上下文、脱敏
│       │   ├── config/          Web 配置、Bean 配置、定时任务
│       │   ├── gateway/         ai（网关接口+两实现）、quota（配额）
│       │   ├── module/          auth / ai / record / exercise / assessment
│       │   │                    / safety / membership / guardian / admin
│       │   └── web/             filter / interceptor / handler
│       └── resources/
│           ├── application.yml
│           ├── db/migration/    V1~V13，54 张表
│           └── mapper/          MyBatis XML
├── frontend/
│   └── src/
│       ├── api/                 request.ts（拦截器）+ index.ts（接口契约）
│       ├── stores/              auth / theme / quota
│       ├── router/              含 meta.role 角色门禁
│       ├── theme/tokens.css     CSS 变量与 Element Plus 映射
│       ├── components/layout/
│       └── views/               28 个页面（account / admin / ai / assessment
│                                / auth / color / dashboard / diary / exercise
│                                / guardian / member / profile / record
│                                / safety / theme / error）
├── docs/                        需求书、设计书、FR-69-覆盖核对表
├── scripts/                     smoke69.py（181 项断言）、ollama_stub.py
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

## 七、已知限制（不假装已做）

69 项功能的行为都在，但其中有 5 项外部能力是**演示实现**，1 项存储是**本地磁盘**，
4 处状态是**单实例内存**。这些必须说清楚，否则会被误认为已达到生产可用：

### 演示实现（接口在、逻辑真、服务商没接）

| 项 | 现状 | 换成真实现要改哪里 |
|---|---|---|
| 短信发送 | `LoggingSmsSender`：验证码真生成、真存库、真校验有效期与频控，但不调用任何服务商，只打印日志并回显给前端（`tide.sms.echo-code=true`） | 新增一个 `SmsSender` 实现类，注入即替换。**上线前必须关掉回显**，否则验证码会泄露到响应体 |
| 实名认证 | 校验位算法是真的（错的身份证会被拒），但没有连公安核验库，姓名与证件不比对 | `AccountService.verify()` 里接一个核验接口；身份证号已只存 SHA-256 摘要，明文不落库 |
| 支付 | `POST /member/orders/{id}/pay` 直接把订单置为 PAID，返回体里写明「演示模式，不会真实扣款」 | 接微信/支付宝回调，回调处理复用同一段幂等逻辑（`MemberMapper.payIfPending`） |
| 大模型 | 需要 `LLM_PROVIDER=cloud` 配 key，或用本地 Ollama。仓库里的 `scripts/ollama_stub.py` 只是兼容桩，**不产生真实回复** | 无代码改动，配 key 或装 Ollama 即可 |
| 向量检索 | 知识库有词频检索兜底；`/api/embeddings` 走同一网关，模型不可用时自动降级为关键词匹配 | 同上，模型可用即生效 |

### 单实例内存状态（多实例部署会失效）

| 项 | 表现 | 原因与替代方案 |
|---|---|---|
| 登录失败锁定 | 各实例独立计数，实际可试次数 = 5 × 实例数；重启清零 | `LoginGuard` 用 `ConcurrentHashMap`。它是纯防爆破措施，丢了只是「多试几次」，不值得为它加一次写库；多实例应换 Redis `INCR + EXPIRE` |
| 短信限流 | 手机号 60 秒/次 + 日上限、单 IP 每日 20 条，均为内存计数，重启清零 | 同上，`SmsIpLimiter` / `SmsCodeService` |
| 监护绑定码 | 6 位绑定码存内存，5 分钟有效 | 多实例需粘性会话，或改存 Redis |
| JWT 黑名单 | `CACHE_STORE=memory` 时重启即丢，已登出的令牌会重新生效直到自然过期（最长 2h） | 生产设 `CACHE_STORE=redis` |

### 其他限制

| 项 | 现状 | 说明 |
|---|---|---|
| 附件存储 | **本地磁盘** `./data/uploads`（`tide.files.dir`） | 单机可用；容器化或多实例要换对象存储（OSS/S3），换的时候只需改这一个类 |
| 敏感词库 | **仅 20 条最小集合** | FR-03/FR-50 要求拦截明显不当词。完整词库需要持续运营与审核，属于运营资产；接口形态与调用位置已就位，换远程词库服务只改 `SensitiveWords` |
| 弱密码库 | **仅内置 18 个** | FR-03 点名了 `12345678`、`password`，已覆盖并扩充到常见变体。完整字典（百万级）会让仓库膨胀几十 MB，生产应换接口查询或布隆过滤器 |
| 图形验证码 | **未做** | 需求书未要求，但生产建议在发短信前加一道，防脚本刷短信费 |
| 定时任务 | `@Scheduled` 单实例 | 多实例会重复执行（周报会生成两份）。上生产需加分布式锁或改调度中心 |
| 量表版权 | MBTI 用自编题 | 正式 MBTI 是注册商标且有版权，`V7` 的题目是按四维度自编的，不能当作官方 MBTI 结果使用 |

---

## 八、重要提示

**这是一个自助工具，不是医疗服务。** 它不能诊断、不能开药、不能替代心理咨询。

如果你或你身边的人正处于危机中，请拨打 **400-161-9995**（全国 24 小时心理援助热线）
或 **120**。应用内的危机识别只是兜底，不构成任何安全保证。
