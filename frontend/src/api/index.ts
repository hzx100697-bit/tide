import { get, post, put, patch, del } from './request'
import type { PageResult } from './types'

export interface LoginVO {
  accessToken: string
  tokenType: string
  expiresIn: number
  userId: number
  nickname: string
  role: string
  ageGroup: string
  vip: boolean
  verifyRequired: boolean
}

export const authApi = {
  login: (account: string, password: string) =>
    post<LoginVO>('/auth/login', { account, password }),

  /**
   * 注册。手机号与验证码都是必填（FR-03 / 需求书 V2.0）。
   * 确认密码不传：它只用于前端拦住打错字，后端无法验证「用户真的看了一遍」。
   */
  register: (payload: {
    username: string
    password: string
    phone: string
    code: string
    nickname?: string
  }) => post<LoginVO>('/auth/register', payload),

  /**
   * 发送短信验证码。
   *
   * 返回的 devEcho / devCode 仅在开发模式（tide.sms.echo-code=true）下有意义：
   * 没有真实短信通道时，验证码只能在日志里看到，回显到前端才让流程可走通。
   * 生产模式这两个字段分别是 false / null，前端不要依赖它们做任何判断。
   */
  sendSms: (phone: string, scene: 'REGISTER' | 'LOGIN' | 'RESET' = 'REGISTER') =>
    post<{ devEcho: boolean; devCode: string | null }>('/auth/sms', { phone, scene }),

  logout: () => post<void>('/auth/logout')
}

export interface QuotaSnapshot {
  dailyRemaining: number
  dailyLimit: number
  hourlyRemaining: number
  hourlyLimit: number
  minutesToNextHour: number
  vip: boolean
}

export const aiApi = {
  quota: () => get<QuotaSnapshot>('/ai/quota'),

  chat: (sessionId: number | null, message: string) =>
    post<{ sessionId: number; reply: string; quota: QuotaSnapshot; crisisLevel: number }>(
      sessionId ? `/ai/sessions/${sessionId}/chat` : '/ai/sessions/chat',
      { message }
    ),

  /**
   * 危机求助资源（FR-38）。
   * 不调模型、不计配额；SOS 页只在有网时尝试刷新，失败就退回内置号码，绝不阻塞。
   */
  crisisResources: () => get<Json>('/ai/crisis/resources')
}

/** 自助索引（FR-69）：不调模型、不计配额，前端也不应做任何 loading 阻塞 */
export interface SelfIndexItem {
  kind: 'EMOTION' | 'DISTORTION' | 'PRACTICE'
  code: string
  title: string
  summary: string
  clue: string
  microAction: string
}

export const selfIndexApi = {
  search: (keyword: string, kind?: string) =>
    get<SelfIndexItem[]>('/self-help-index', { keyword, kind, limit: 8 }),

  byKind: (kind: string) => get<SelfIndexItem[]>('/self-help-index', { kind })
}

/**
 * 情绪字典（FR-09 维度①②）。
 *
 * 两级结构：大类（如「焦虑」）下面挂细分词（如「心慌」）：
 * 一次取回整棵树，避免用户每点一次大类就要多等一次网络往返。
 */
export interface EmotionWord {
  id: number
  code: string
  name: string
}

export interface EmotionCategory {
  id: number
  code: string
  name: string
  words: EmotionWord[]
}

export const emotionApi = {
  tree: () => get<EmotionCategory[]>('/emotions/tree')
}

/** 时段：早上 / 中午 / 晚上 / 全天 */
export type MoodSlot = 'MORNING' | 'NOON' | 'EVENING' | 'DAY'

/** 心情色彩（FR-10）。没选颜色时为 undefined */
export interface MoodColorVO {
  /** 混合后的颜色，如 #a1b2c3 */
  hex: string
  /** 系统匹配到的色名，如「竹青」 */
  autoName?: string
  /** 用户自定义名，非空时应优先展示 */
  customName?: string
  /** 情绪语义 */
  meaning?: string
  /** 解读文案 */
  interpretation?: string
  /** 混合配方 */
  ingredients?: { hex: string; weight: number }[]
}

export interface MoodRecordVO {
  id: number
  recordDate: string
  /** 情绪大类 id */
  emotionId: number
  /** 大类中文名，如「焦虑」 */
  emotionName?: string
  /** 细分情绪词，如「心慌」，可能为空 */
  emotionWord?: string
  slot: MoodSlot
  /** 时段中文名，如「早上」 */
  slotLabel?: string
  /** 强度 0~100 */
  intensity: number
  note?: string
  /**
   * 后端由大类折算出的 1~10 分，只服务于旧的日历着色。
   * 前端不再展示也不再提交它——新页面用 emotionId / emotionName。
   */
  moodScore?: number
  /** 心情色彩（FR-10），没选颜色时不存在 */
  color?: MoodColorVO
}

/** 新建记录的入参：只有这四个字段由用户填写 */
export interface MoodRecordCreatePayload {
  recordDate: string
  emotionId: number
  emotionWord?: string
  slot?: MoodSlot
  intensity: number
  note?: string
  /** 色彩配方（FR-10）。选填，最多 4 个 */
  colors?: { hex: string; weight?: number }[]
  /** 用户自定义色名 */
  colorName?: string
}

export const recordApi = {
  list: (page = 1, size = 20) =>
    get<PageResult<MoodRecordVO>>('/mood-records', { page, size }),

  recent: (days = 30) => get<MoodRecordVO[]>('/mood-records/recent', { days }),

  create: (payload: MoodRecordCreatePayload) => post<MoodRecordVO>('/mood-records', payload),

  remove: (id: number) => del<void>(`/mood-records/${id}`)
}

/** 色彩混合结果（FR-10） */
export interface MixResult {
  hex: string
  name: string
  meaning: string
  interpretation: string
  valence: number
  arousal: number
  ingredients: string[]
  weights: number[] | null
}

/**
 * 心情色彩接口。
 *
 * preview 用于「保存前确认色名」：前端虽然有一份本地算法做实时预览，
 * 但那只是为了让拖滑块不卡；最终写进库里的色名以这里为准。
 * 两处算法若哪天不一致，用户会看到「选的时候叫竹青，保存后变墨绿」，
 * 所以两边都有注释互相指路，改一处必须改另一处。
 */
export const colorApi = {
  preview: (colors: { hex: string; weight?: number }[]) =>
    post<MixResult | null>('/mood-colors/preview', { colors }),

  palette: (valence?: number, arousal?: number) =>
    get<{ name: string; hex: string; valence: number; arousal: number; meaning: string }[]>(
      '/mood-colors/palette',
      valence != null && arousal != null ? { valence, arousal } : undefined
    )
}

// ---------------------------------------------------------------------------
// 七栏思维记录（FR-19）
// ---------------------------------------------------------------------------

/** 一条情绪及其强度。强度可空——用户可能只想说「我很难受」，不想打分 */
export interface ThoughtEmotion {
  name: string
  /** 练习前强度 0~100 */
  intensity: number | null
  /** 练习后强度 0~100。null 表示还没回访填写，不是「降到 0 了」 */
  intensityAfter?: number | null
}

/** 认知扭曲标签 */
export interface DistortionTag {
  code: string
  name: string
  definition: string
  practice?: string
}

export interface ThoughtRecordVO {
  id: number
  situation: string
  autoThought: string
  emotions: ThoughtEmotion[]
  evidenceFor?: string
  evidenceAgainst?: string
  distortions: DistortionTag[]
  alternative?: string
  outcome?: string
  aiSuggested: boolean
  /** USER / TEMPLATE / AI */
  source?: string
  /** 事情发生时间，空表示按创建时间 */
  occurredAt?: string
  /** 已填栏数 0~7，前端据此显示「完成 5/7 栏」 */
  filledCount: number
  /** 情绪强度整体下降值。null 表示还没回访填写，不能显示成「下降 0」 */
  intensityDrop?: number | null
  createdAt: string
  updatedAt: string
  version: number
}

/**
 * 新建/更新七栏记录的入参。
 *
 * 只有 situation 与 autoThought 必填，其余留空也能保存。
 * 这不是偷懒：用户常常写到第 3 栏就写不动了，这时保存下来比写完整更重要。
 * 强制七栏必填的结果是绝大多数人在第 5 栏放弃，一条都不留。
 */
export interface ThoughtRecordPayload {
  situation?: string
  autoThought?: string
  evidenceFor?: string
  evidenceAgainst?: string
  alternative?: string
  outcome?: string
  emotions?: ThoughtEmotion[]
  distortionCodes?: string[]
  aiSuggested?: boolean
  /** 来源：USER / TEMPLATE / AI */
  source?: string
  /** 事情实际发生时间，选填 */
  occurredAt?: string
}

export const thoughtApi = {
  page: (page = 1, size = 20) =>
    get<PageResult<ThoughtRecordVO>>('/thought-records', { page, size }),

  detail: (id: number) => get<ThoughtRecordVO>(`/thought-records/${id}`),

  create: (payload: ThoughtRecordPayload) =>
    post<ThoughtRecordVO>('/thought-records', payload),

  update: (id: number, payload: ThoughtRecordPayload) =>
    put<ThoughtRecordVO>(`/thought-records/${id}`, payload),

  remove: (id: number) => del<void>(`/thought-records/${id}`),

  /** 十类扭曲字典（FR-21 学习库入口）。不调模型、不计配额 */
  distortions: () => get<DistortionTag[]>('/distortions'),

  distortion: (code: string) => get<DistortionTag>(`/distortions/${code}`),

  /**
   * 分析一条**已保存**的记录（FR-20）。
   *
   * 为什么不接收裸文本：分析结果要落回记录本身（aiSuggested、扭曲标签），
   * 没有记录 id 就没有可以落回去的地方，结果只能停留在屏幕上一次。
   *
   * 这个接口不会因为 AI 不可用而失败——模型挂了会自动回落本地规则，
   * 返回 source='RULE' 并在 notice 里说明。所以调用方不需要写两套渲染分支。
   */
  analyze: (id: number) => post<AnalysisResult>(`/thought-records/${id}/analyze`, {})
}

/** AI/规则识别结果（FR-20 输出：候选扭曲 + 温和反馈 + 替代表述 + 反对证据方向） */
export interface AnalysisResult {
  items: { code: string; name: string; reason: string; source: string }[]
  /** 温和反馈，≤400 字。不评判、不催促 */
  feedback: string
  /** 替代表述建议，降级时可能为 null */
  alternative: string | null
  /** 反对证据的思考方向 */
  evidenceDirections: string[]
  source: 'AI' | 'RULE'
  /** 降级说明，正常时为 undefined */
  notice?: string
}

// ---------------------------------------------------------------------------
// 测评（FR-24 ~ FR-32）
// ---------------------------------------------------------------------------

export interface ScaleSummary {
  code: string
  name: string
  category: 'MENTAL' | 'PERSONALITY' | 'CAREER' | string
  categoryLabel: string
  description: string
  itemCount: number
  estimatedMinutes: number
  disclaimer: string
}

/** 选项不带 dim/pole：那是计分内部字段，前端知道只会写出依赖它的渲染逻辑 */
export interface ScaleQuestion {
  no: number
  text: string
  options: { text: string; value: number }[]
}

export interface ScaleDetail {
  code: string
  name: string
  category: string
  categoryLabel: string
  description: string
  itemCount: number
  disclaimer: string
  questions: ScaleQuestion[]
  /** 有未提交的草稿就直接续答，不必重新开始 */
  draftAssessmentId: number | null
  /** 上次提交距今几天 */
  daysSinceLastSubmit: number | null
  /** 间隔过短时的提示文案，空表示不必提示 */
  intervalWarning: string | null
}

export interface AssessmentVO {
  id: number
  scaleCode: string
  scaleName: string
  status: string
  itemCount: number
  answeredCount: number
  answers: Record<string, number>
  startedAt: string
  submittedAt: string | null
}

export interface AssessmentResult {
  assessmentId: number
  scaleCode: string
  scaleName: string
  category: string
  categoryLabel: string
  totalScore: number
  levelCode: string
  levelLabel: string
  /** 风险标记。为 true 时必须展示求助资源，且不能被总分掩盖 */
  riskFlag: boolean
  /** 分项明细：成分分 / 维度条形 / 雷达。结构随量表类型变 */
  detail: Record<string, unknown> | null
  meaning: string
  levelExplanation: string
  limitation: string
  nextActions: string[]
  disclaimer: string
  /** 未成年人提示，成年人为 null */
  minorNotice: string | null
  previousScore: number | null
  /** 与上次的差值，正数表示升高。无可比对象时为 null */
  scoreDelta: number | null
  createdAt: string
}

export const assessmentApi = {
  scales: () => get<ScaleSummary[]>('/scales'),

  scale: (code: string) => get<ScaleDetail>(`/scales/${code}`),

  start: (scaleCode: string) => post<AssessmentVO>('/assessments', { scaleCode }),

  /** 用 PATCH：语义是「更新这次的作答集合」，靠唯一键 UPSERT，天然幂等 */
  saveAnswers: (id: number, answers: Record<number, number>) =>
    patch<AssessmentVO>(`/assessments/${id}/answers`, { answers }),

  submit: (id: number) => post<AssessmentResult>(`/assessments/${id}/submit`, {}),

  result: (id: number) => get<AssessmentResult>(`/assessments/${id}/result`),

  history: (scaleCode?: string, limit = 20) =>
    get<AssessmentResult[]>('/assessments/history', { scaleCode, limit }),

  trend: (scaleCode: string, limit = 30) =>
    get<{ date: string; score: number; levelCode: string }[]>('/assessments/trend', {
      scaleCode,
      limit
    })
}

// ---------------------------------------------------------------------------
// DIY 日记（FR-13）
// ---------------------------------------------------------------------------

export interface DiarySummary {
  id: number
  title: string
  excerpt: string
  entryDate: string
  background: string
  status: 'DRAFT' | 'PUBLISHED' | string
  wordCount: number
  /** 关联当天心情的颜色，供卡片左侧色条 */
  moodColorHex?: string
  moodColorName?: string
  updatedAt: string
  draftSavedAt?: string
}

export interface DiaryDetail {
  id: number
  title: string
  content: string
  entryDate: string
  background: string
  status: string
  wordCount: number
  moodRecordId?: number
  moodColorHex?: string
  moodColorName?: string
  moodEmotionName?: string
  createdAt: string
  updatedAt: string
  draftSavedAt?: string
  version: number
}

export interface DiarySavePayload {
  title?: string
  content: string
  entryDate?: string
  background?: string
  status?: 'DRAFT' | 'PUBLISHED'
  /** 关联当天心情记录。后端会校验归属，不能填别人的 */
  moodRecordId?: number
  /** 自动保存时传 true：只更新草稿时间，不改 DRAFT/PUBLISHED 状态 */
  autoSave?: boolean
  version?: number
}

export interface EditorConfig {
  backgrounds: { key: string; label: string }[]
  emojis: { name: string; items: string[] }[]
  todayMoodRecordId: number | null
  todayMoodColorHex: string | null
}

export const diaryApi = {
  page: (status = 'PUBLISHED', page = 1, size = 20) =>
    get<PageResult<DiarySummary>>('/diary-entries', { status, page, size }),

  detail: (id: number) => get<DiaryDetail>(`/diary-entries/${id}`),

  create: (payload: DiarySavePayload) => post<DiaryDetail>('/diary-entries', payload),

  update: (id: number, payload: DiarySavePayload) =>
    put<DiaryDetail>(`/diary-entries/${id}`, payload),

  remove: (id: number) => del<void>(`/diary-entries/${id}`),

  /** 没有草稿时返回 null，不是 404——「没有草稿」是正常状态 */
  latestDraft: () => get<DiaryDetail | null>('/diary-entries/draft'),

  editorConfig: () => get<EditorConfig>('/diary-entries/editor-config'),

  dates: (from: string, to: string) => get<string[]>('/diary-entries/dates', { from, to })
}

// ---------------------------------------------------------------------------
// 仪表盘（FR-40）
// ---------------------------------------------------------------------------

export interface DashboardVO {
  days: number
  today: {
    id: number
    emotionName: string
    emotionWord: string | null
    intensity: number
    colorHex: string | null
    colorName: string | null
    slot: string
  } | null
  /** 连续记录天数。口径是「每日任一记录即计」，不只看心情记录 */
  streak: number
  recordDays: number
  thoughtCount: number
  diaryCount: number
  /** 只含有记录的那些天，不补空白日期 */
  series: {
    date: string
    /** 当天所有记录强度的均值。字段名必须与后端一致，否则图上一条线都没有 */
    avgIntensity?: number
    recordCount?: number
    colorHex?: string | null
    colorName?: string | null
    emotionName?: string
  }[]
  emotions: { name: string; count: number; percent: number }[]
  /** 无数据为 null，不是 0 */
  sleepEfficiency: number | null
  assessments: {
    scaleCode: string
    scaleName: string
    levelCode: string
    levelLabel: string
    totalScore: number
    date: string
    mental: boolean
  }[]
  pendingActivities: {
    id: number
    title: string
    planDate?: string
    status?: string
  }[]
}

export const dashboardApi = {
  get: (days = 7) => get<DashboardVO>('/review/dashboard', { days })
}

// =====================================================================
// 以下为 69 项功能补齐后的接口（FR-04~08/11~18/22~23/34~36/39/41~45/49~68）
// 统一用 Record<string, any> 承载结构：这些接口字段多、调整频繁，
// 逐字段定义类型会让前端改一次后端就编译不过，收益低于成本。
// 关键页面仍在使用处做运行时兜底（?? [] / ?? 0）。
// =====================================================================

export type Json = Record<string, any>

/** FR-11/12/18 日历、纪念日、倒计时、月度统计 */
export const calendarApi = {
  get: (year?: number, month?: number, granularity = 'MONTH') =>
    get<Json>('/calendar', { year, month, granularity }),
  anniversaries: () => get<Json>('/anniversaries'),
  create: (body: Json) => post<Json>('/anniversaries', body),
  update: (id: number, body: Json) => put<Json>(`/anniversaries/${id}`, body),
  remove: (id: number) => del<void>(`/anniversaries/${id}`)
}

/** FR-15/16 睡眠日志与效率 */
export const sleepApi = {
  save: (body: Json) => post<Json>('/sleep-logs', body),
  list: (days = 30) => get<Json>('/sleep-logs', { days })
}

/** FR-17 快速打卡 */
export const checkinApi = {
  create: (moodScore: number, note?: string) => post<Json>('/checkins', { moodScore, note }),
  list: (days = 30) => get<Json[]>('/checkins', { days })
}

/** FR-14 附件 */
export const attachmentApi = {
  upload: (file: File, ownerType: 'DIARY' | 'THOUGHT', ownerId: number, durationSec?: number) => {
    const fd = new FormData()
    fd.append('file', file)
    fd.append('ownerType', ownerType)
    fd.append('ownerId', String(ownerId))
    if (durationSec) fd.append('durationSec', String(durationSec))
    return post<Json>('/attachments', fd)
  },
  list: (ownerType: string, ownerId: number) =>
    get<Json[]>('/attachments', { ownerType, ownerId }),
  remove: (id: number) => del<void>(`/attachments/${id}`)
}

/** FR-22/23/39 行为激活、情景练习、安全计划 */
export const exerciseApi = {
  activities: () => get<Json>('/activities'),
  createActivity: (body: Json) => post<Json>('/activities', body),
  completeActivity: (id: number, moodAfter?: number) =>
    post<void>(`/activities/${id}/complete`, { moodAfter }),
  undoActivity: (id: number) => post<void>(`/activities/${id}/undo`),
  removeActivity: (id: number) => del<void>(`/activities/${id}`),

  scenarios: () => get<Json>('/scenarios'),
  createScenario: (body: Json) => post<Json>('/scenarios', body),
  completeScenario: (id: number, actualAnxiety?: number) =>
    post<void>(`/scenarios/${id}/complete`, { actualAnxiety }),
  removeScenario: (id: number) => del<void>(`/scenarios/${id}`),

  safetyPlan: () => get<Json>('/safety-plan'),
  saveSafetyPlan: (body: Json) => put<Json>('/safety-plan', body)
}

/** FR-34/35/36/41/42 知识库问答、建议、报告、徽章 */
export const insightApi = {
  askKnowledge: (question: string) => post<Json>('/ai/knowledge/ask', { question }),
  insights: (days = 7) => get<Json>('/ai/insights', { days }),
  report: (type: 'WEEKLY' | 'MONTHLY' | 'MIND_WEEKLY', anchor?: string) =>
    get<Json>(`/reports/${type}`, { anchor }),
  badges: () => get<Json>('/badges')
}

/** FR-50~52/57~59 个人中心、设备、通知与隐私 */
export const profileApi = {
  get: () => get<Json>('/profile'),
  nickname: (nickname: string) => put<Json>('/profile/nickname', { nickname }),
  avatar: (avatar: string) => put<Json>('/profile/avatar', { avatar }),
  bio: (bio: string) => put<Json>('/profile/bio', { bio }),

  settings: () => get<Json>('/account/settings'),
  saveSettings: (body: Json) => put<Json>('/account/settings', body),

  devices: () => get<Json[]>('/account/devices'),
  revokeDevice: (id: number) => del<void>(`/account/devices/${id}`),
  revokeOthers: (keepId?: number) =>
    post<void>(`/account/devices/revoke-others${keepId ? `?keepId=${keepId}` : ''}`),

  consentStatus: () => get<Json>('/consents'),
  consent: (body: Json) => post<Json>('/consents', body),
  guardianConsent: (guardianPhone: string) =>
    post<Json>('/consents/guardian', { guardianPhone }),

  verifyStatus: () => get<Json>('/auth/verify/status'),
  verify: (realName: string, idCard: string) =>
    post<Json>('/auth/verify', { realName, idCard }),

  changePassword: (body: Json) => post<Json>('/account/password', body),
  /** 改密验证码：发给当前账号绑定的手机号，前端不需要知道号码 */
  passwordCode: () => post<Json>('/account/password/code'),
  forgotPassword: (body: Json) => post<void>('/auth/password/forgot', body),

  exportData: () => post<Json>('/account/export'),
  exports: () => get<Json[]>('/account/exports'),
  deletion: () => get<Json>('/account/deletion'),
  requestDeletion: (reason: string, confirm: string) =>
    post<Json>('/account/deletion', { reason, confirm }),
  cancelDeletion: () => del<void>('/account/deletion')
}

/** FR-60~64 主题、壁纸、配色 */
export const themeApi = {
  themes: () => get<Json[]>('/themes'),
  wallpapers: () => get<Json[]>('/wallpapers'),
  current: () => get<Json>('/theme/current'),
  save: (body: Json) => put<Json>('/theme/current', body),
  palettes: () => get<Json[]>('/theme/palettes'),
  createPalette: (body: Json) => post<Json>('/theme/palettes', body),
  updatePalette: (id: number, body: Json) => put<Json>(`/theme/palettes/${id}`, body),
  removePalette: (id: number) => del<void>(`/theme/palettes/${id}`),
  exportPalette: (id: number) => get<Json>(`/theme/palettes/${id}/export`),
  importPalette: (tokens: Json) => post<Json>('/theme/palettes/import', { tokens })
}

/** FR-49/65~68 会员 */
export const memberApi = {
  plans: () => get<Json>('/vip/plans'),
  features: () => get<Json[]>('/vip/features'),
  status: () => get<Json>('/vip/status'),
  createOrder: (planCode: string) => post<Json>('/vip/orders', { planCode }),
  pay: (orderNo: string) => post<Json>(`/vip/orders/${orderNo}/pay`, { channel: 'DEMO' }),
  orders: () => get<Json[]>('/vip/orders'),
  trial: () => post<Json>('/vip/trial'),
  studentStatus: () => get<Json>('/student/status'),
  verifyStudent: (body: Json) => post<Json>('/student/verify', body)
}

/** FR-43/45/53/54/55 未成年与监护 */
export const minorApi = {
  status: () => get<Json>('/minor/status'),
  heartbeat: (minutes = 1) => post<Json>('/minor/heartbeat', { minutes }),
  bindCode: () => post<Json>('/minor/bind-code'),
  bind: (code: string, relation?: string) => post<Json>('/guardian/bind', { code, relation }),
  confirmBind: (id: number) => post<Json>(`/guardian/bind/${id}/confirm`),
  bindings: () => get<Json[]>('/guardian/bindings'),
  revoke: (id: number) => del<void>(`/guardian/bindings/${id}`),
  overview: (childId: number) => get<Json>(`/guardian/children/${childId}/overview`),
  setLimit: (childId: number, dailyLimitMin: number) =>
    put<Json>(`/guardian/children/${childId}/limit`, { dailyLimitMin }),
  appeals: () => get<Json[]>('/appeals'),
  appeal: (body: Json) => post<Json>('/appeals', body)
}

/** FR-58 站内消息 */
export const notifyApi = {
  list: () => get<Json>('/notifications'),
  read: (id: number) => post<void>(`/notifications/${id}/read`),
  readAll: () => post<void>('/notifications/read-all')
}

/** FR-46/47/48 管理端 */
export const adminApi = {
  prompts: (scene = 'CHAT') => get<Json[]>('/admin/prompts', { scene }),
  createPrompt: (body: Json) => post<Json>('/admin/prompts', body),
  enablePrompt: (id: number, scene: string) =>
    post<Json>(`/admin/prompts/${id}/enable?scene=${scene}`),

  bases: () => get<Json[]>('/admin/knowledge/bases'),
  createBase: (title: string, category: string) =>
    post<Json>('/admin/knowledge/bases', { title, category }),
  updateBase: (id: number, body: Json) => put<void>(`/admin/knowledge/bases/${id}`, body),
  removeBase: (id: number) => del<void>(`/admin/knowledge/bases/${id}`),
  chunks: (id: number) => get<Json[]>(`/admin/knowledge/bases/${id}/chunks`),
  addChunk: (id: number, content: string) =>
    post<void>(`/admin/knowledge/bases/${id}/chunks`, { content }),
  removeChunk: (chunkId: number, baseId: number) =>
    del<void>(`/admin/knowledge/chunks/${chunkId}?baseId=${baseId}`),

  audit: (params: Json) => get<Json>('/admin/audit', params),
  reviewQueue: () => get<Json>('/admin/review-queue'),
  reviewAppeal: (id: number, approve: boolean, note: string) =>
    post<Json>(`/admin/appeals/${id}/review`, { approve, note }),
  reviewStudent: (id: number, approve: boolean, reason: string) =>
    post<Json>(`/admin/students/${id}/review`, { approve, reason })
}
