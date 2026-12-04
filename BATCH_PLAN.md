# 施工批次计划

> 一批 = 一次会话。开新会话只说两句：「按 BATCH_PLAN 的 Bxx 执行」「先读 AGENTS.md 和 PROGRESS.md」。

| 批次 | 模块 | FR 数 | 预计 |
|---|---|---|---|
| B00 | 基线固化 | 0 | 1-2h |
| B01 | 账号与身份 | 8 | 4-5h |
| B02 | 记录板块 | 10 | 6-8h |
| B03 | CBT 练习 | 6 | 5-6h |
| B04 | 测评板块 | 9 | 6-8h |
| B05 | AI 辅助 | 4 | 4-5h |
| B06 | 安全与危机 | 3 | 3-4h |
| B07 | 回顾与成长 | 3 | 3-4h |
| B08 | 个人中心 | 6 | 3-4h |
| B09 | 主题与个性化 | 5 | 3-4h |
| B10 | 会员服务 | 5 | 4-5h |
| B11 | 未成年与家长 | 7 | 4-5h |
| B12 | 系统管理 | 3 | 2-3h |
| B13 | 全链路联调 | 69 | 4-6h |
| B14 | 验收清单 | 69 | 4-6h |
| B15 | 答辩材料 | 0 | 2-3h |

---

## B00 基线固化

**目标**：建 AGENTS.md / PROGRESS.md / 验证脚本；补 FR 标注；固定启动姿势

**预计**：1-2h

**改动范围**：

- `AGENTS.md`
- `PROGRESS.md`
- `scripts/verify-batch.ps1`
- `scripts/start-backend.ps1`

**验收**：四个文件就位，agent 能在 5 分钟内上手

**完成定义**：验收通过 + PROGRESS.md 状态更新 + 一次 commit

---

## B01 账号与身份

**目标**：FR-01~08 收口：实名判定、游客模式、数据导出删除补全

**预计**：4-5h

**改动范围**：

- `module/auth/**`
- `module/account/**`
- `views/Login.vue`
- `views/Register.vue`

**覆盖 FR**：FR-01、FR-02、FR-03、FR-04、FR-05、FR-06、FR-07、FR-08

**验收**：注册/登录/找回密码全链路 curl 通过；游客可浏览，保存时提示登录

**完成定义**：验收通过 + PROGRESS.md 状态更新 + 一次 commit

---

## B02 记录板块

**目标**：FR-09~18：日历聚合、纪念日、睡眠效率、富媒体上传

**预计**：6-8h

**改动范围**：

- `module/record/**`
- `module/diary/**`
- `views/Dashboard.vue`
- `views/Calendar.vue`
- `views/Diary.vue`

**覆盖 FR**：FR-09、FR-10、FR-11、FR-12、FR-13、FR-14、FR-15、FR-16、FR-17、FR-18

**验收**：记录→日历→仪表盘数据一致；上传图片可回显

**完成定义**：验收通过 + PROGRESS.md 状态更新 + 一次 commit

---

## B03 CBT 练习

**目标**：FR-19~23,69：七栏记录、扭曲识别、行为激活、情景练习

**预计**：5-6h

**改动范围**：

- `module/exercise/**`
- `views/Exercise.vue`
- `views/ThoughtRecord.vue`
- `views/SelfIndex.vue`

**覆盖 FR**：FR-19、FR-20、FR-21、FR-22、FR-23、FR-69

**验收**：七栏可存草稿；扭曲候选≤4 且可采纳/忽略；索引不调模型

**完成定义**：验收通过 + PROGRESS.md 状态更新 + 一次 commit

---

## B04 测评板块

**目标**：FR-24~32：6 个量表 + 评分 + 解读 + 历史趋势

**预计**：6-8h

**改动范围**：

- `module/assessment/**`
- `views/Assessment.vue`
- `components/ScoreTrend.vue`

**覆盖 FR**：FR-24、FR-25、FR-26、FR-27、FR-28、FR-29、FR-30、FR-31、FR-32

**验收**：6 个量表可完成并出分；结果含免责声明；历史可对比

**完成定义**：验收通过 + PROGRESS.md 状态更新 + 一次 commit

---

## B05 AI 辅助

**目标**：FR-33~36：对话、知识库问答、周报生成

**预计**：4-5h

**改动范围**：

- `module/ai/**`
- `gateway/ai/**`
- `views/Chat.vue`

**覆盖 FR**：FR-33、FR-34、FR-35、FR-36

**验收**：对话可用；配额耗尽返回明确提示；知识库低相似度拒答

**完成定义**：验收通过 + PROGRESS.md 状态更新 + 一次 commit

---

## B06 安全与危机

**目标**：FR-37~39：分级响应、SOS、安全计划持久化

**预计**：3-4h

**改动范围**：

- `module/safety/**`
- `views/Safety.vue`

**覆盖 FR**：FR-37、FR-38、FR-39

**验收**：危机词命中先于 AI 调用；SOS 免登录可用；安全计划可存可读

**完成定义**：验收通过 + PROGRESS.md 状态更新 + 一次 commit

---

## B07 回顾与成长

**目标**：FR-40~42：仪表盘、周报月报、连续打卡

**预计**：3-4h

**改动范围**：

- `module/review/**`
- `module/dashboard/**`
- `views/Dashboard.vue`

**覆盖 FR**：FR-40、FR-41、FR-42

**验收**：图表数据来自真实记录；连续天数跨月正确

**完成定义**：验收通过 + PROGRESS.md 状态更新 + 一次 commit

---

## B08 个人中心

**目标**：FR-50~52,57~59：资料、改密、设备管理、通知偏好

**预计**：3-4h

**改动范围**：

- `module/profile/**`
- `module/account/**`
- `views/Profile.vue`

**覆盖 FR**：FR-50、FR-51、FR-52、FR-57、FR-58、FR-59

**验收**：改密后旧 Token 失效；设备列表可强制下线

**完成定义**：验收通过 + PROGRESS.md 状态更新 + 一次 commit

---

## B09 主题与个性化

**目标**：FR-60~64：预设、调色盘、壁纸、明暗字号、定时切换

**预计**：3-4h

**改动范围**：

- `module/theme/**`
- `views/Theme.vue`
- `styles/tokens.css`

**覆盖 FR**：FR-60、FR-61、FR-62、FR-63、FR-64

**验收**：切换即时生效且刷新后保持；5 档字号不破版

**完成定义**：验收通过 + PROGRESS.md 状态更新 + 一次 commit

---

## B10 会员服务

**目标**：FR-49,65~68：订阅、权益校验、支付回调、学生认证

**预计**：4-5h

**改动范围**：

- `module/member/**`
- `views/Member.vue`

**覆盖 FR**：FR-49、FR-65、FR-66、FR-67、FR-68

**验收**：未成年禁止购买；到期降级只限新增不删数据

**完成定义**：验收通过 + PROGRESS.md 状态更新 + 一次 commit

---

## B11 未成年与家长

**目标**：FR-43~45,53~56：青少年模式、分级、时段、家长端

**预计**：4-5h

**改动范围**：

- `module/minor/**`
- `views/Parent.vue`

**覆盖 FR**：FR-43、FR-44、FR-45、FR-53、FR-54、FR-55、FR-56

**验收**：家长端字段在 SQL 层限定；深夜限制给 SOS 留白名单

**完成定义**：验收通过 + PROGRESS.md 状态更新 + 一次 commit

---

## B12 系统管理

**目标**：FR-46~48：知识库维护、提示词配置、审计日志

**预计**：2-3h

**改动范围**：

- `module/admin/**`
- `views/Admin.vue`

**覆盖 FR**：FR-46、FR-47、FR-48

**验收**：仅 ADMIN 可见；变更留版本记录

**完成定义**：验收通过 + PROGRESS.md 状态更新 + 一次 commit

---

## B13 全链路联调

**目标**：按 12 个模块走一遍主流程，修断点

**预计**：4-6h

**改动范围**：全仓库

**覆盖 FR**：

**验收**：一条脚本从空库跑通：注册→记录→练习→测评→AI→导出

**完成定义**：验收通过 + PROGRESS.md 状态更新 + 一次 commit

---

## B14 验收清单

**目标**：对照第 8 章 AC 逐条过，补测试

**预计**：4-6h

**改动范围**：

- `backend/src/test/**`

**覆盖 FR**：

**验收**：AC 全绿或明确标注豁免理由

**完成定义**：验收通过 + PROGRESS.md 状态更新 + 一次 commit

---

## B15 答辩材料

**目标**：部署说明、架构图、演示脚本、录屏分镜

**预计**：2-3h

**改动范围**：

- `docs/**`

**验收**：陌生人照文档能跑起来

**完成定义**：验收通过 + PROGRESS.md 状态更新 + 一次 commit

---
