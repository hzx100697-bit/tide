# AGENTS.md

> 任何 agent 进入本仓库，**先读完这一页再动手**。
> 这里写的是「不许重新摸索」的事实。读完能省 15 分钟试错。

---

## 1. 这个项目是什么

**潮汐 Tide**：面向大学生情绪困扰的自助 CBT Web 应用。毕设项目。

- 后端：Spring Boot 3.2.5 + Java 17 + MyBatis
- 前端：Vue 3.5 + TypeScript + Element Plus + Pinia
- 数据库：MySQL 8.0（**端口 3308，不是 3306**）
- 缓存：Redis（可选，本机没有）

需求文档：`docs/需求分析说明书.md`（V4.1，69 个 FR）
设计文档：`docs/系统设计说明书.md`

**唯一进度真相**：仓库根目录的 `PROGRESS.md`。动手前先看它，收工前先改它。

---

## 2. 环境事实（踩过的坑，不要再踩）

| 事实 | 值 | 说明 |
|---|---|---|
| MySQL 端口 | **3308** | 默认 3306 连不上 |
| 数据库名 | `tide` | V1 脚本里有 CREATE DATABASE |
| 密码 | 环境变量 `DB_PASSWORD` | **仓库里不许写明文** |
| 缓存开关 | `CACHE_STORE=memory` | 本机没 Redis，必须显式传 |
| 前端代理 | `vite.config.ts` → 8080 | 后端默认 8080 |
| 编码 | `utf8mb4` | 执行 SQL 必须带 `--default-character-set=utf8mb4`，否则中文报 `ERROR 1406` |

### ❌ 不要做的事

1. `nohup mvn spring-boot:run &` → 会 `fork: Resource temporarily unavailable`
   **正确姿势**：`mvn -q -DskipTests package` 然后 `java -jar target/*.jar`
2. 直接 `git push` → 网络不稳，会超时或 `Empty reply from server`
   **正确姿势**：走 `scripts/push_via_api.py`（GitHub Data API 建 blob/tree/commit）
3. 修改 `V1__init.sql` → 已执行过的环境会不一致
   **正确姿势**：新增 `V14__xxx.sql` 迁移
4. 在代码里写数据库密码、API Key

---

## 3. 启动与验证（照抄）

### 数据库

```bash
mysql -u root -p -P 3308 --default-character-set=utf8mb4 < backend/src/main/resources/db/migration/V1__init.sql
mysql -u root -p -P 3308 --default-character-set=utf8mb4 < backend/src/main/resources/db/migration/V2__seed.sql
# …按编号顺序执行到最新
```

### 后端

```bash
cd backend
mvn -q -DskipTests package
DB_PASSWORD=<密码> CACHE_STORE=memory java -jar target/tide-backend-1.0.0-SNAPSHOT.jar
```

启动成功判定：日志出现 `Started TideApplication`，**不要看 `/actuator/health`**
（`CACHE_STORE=memory` 时 Redis 探测会被自动关闭，若仍 DOWN 说明配置没生效）。

### 前端

```bash
cd frontend
npm run build        # 必过，0 类型错误
npm run dev          # 开发
```

### 一批的验收

```powershell
.\scripts\verify-batch.ps1 B02
```

脚本做三件事：编译后端 → 构建前端 → 跑该批 FR 对应的 curl 冒烟。

---

## 4. 代码约定

### 分层（不许越层）

```
views/         只渲染，不发请求
  ↓
stores/        Pinia，管状态
  ↓
composables/   业务逻辑复用
  ↓
api/           接口封装，一个模块一个文件
  ↓
utils/
```

后端：

```
module/<域>/
  controller/   收参、校验、返回 Result，不写业务
  service/      业务逻辑，接口 + impl
  mapper/       MyBatis 接口
  entity/       与表一一对应
  dto/          入参
  vo/           出参
```

### FR 标注（**强制**）

每个功能必须在 **Controller 类注释** 和 **Service 实现类注释** 里出现对应 FR 编号：

```java
/**
 * 心情记录
 * FR-09 每日心情记录
 */
@RestController
@RequestMapping("/api/v1/moods")
public class MoodRecordController { ... }
```

前端页面同理，在 `<script setup>` 顶部注释：

```ts
// FR-09 每日心情记录
```

**没有标注 = 审计时判定为未实现。** 这条规矩是为了让 `PROGRESS.md` 能自动核对。

### 响应体

统一 `Result<T>`：`{ code, message, data, traceId }`。错误码集中在 `common/result/ErrorCode`。

### 权限

`@RequireVip`、`@RequireAdult`、`@RequireAdmin` 注解 + `AuthInterceptor`。
**家长端字段在 SQL 层限定**，不靠前端隐藏。

---

## 5. 每批的标准动作（照做，别自由发挥）

1. 读 `PROGRESS.md`，找到本批要做的 FR
2. 读需求书里**这几个 FR** 的章节（不要通读全文）
3. 列改动清单（写给自己看，3-5 行）
4. 后端 → 前端 → 迁移脚本，顺序不能反
5. 跑 `.\scripts\verify-batch.ps1 <批次号>`
6. 通过后更新 `PROGRESS.md` 的状态和证据文件
7. 一次 commit，message 格式：`feat(B02): FR-11 日历视图`

**一批不通过，不许开下一批。** 半成品堆着比没做更糟。

---

## 6. 文档索引

| 要查什么 | 看哪里 |
|---|---|
| 功能怎么定义 | `docs/需求分析说明书.md` 第 4 章 |
| 验收标准 | 同上 第 8 章（AC-xx） |
| 表结构 | `backend/src/main/resources/db/migration/` |
| 架构决策 | `docs/系统设计说明书.md` 第四篇 |
| 本轮做什么 | `BATCH_PLAN.md` |
| 做到哪了 | `PROGRESS.md` |

---

## 7. 上下文纪律

- 需求书 525 段 / 149 张表，**不要整份读**，按 FR 号定位
- 一个会话只做一批，做完就结束，不要顺手改别的模块
- 历史决策写在 commit message 和 `PROGRESS.md`，不要依赖会话记忆
