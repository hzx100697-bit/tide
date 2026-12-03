import { get, post, del } from './request'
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
    )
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
