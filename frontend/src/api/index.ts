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

  register: (payload: { username: string; password: string; phone?: string; nickname?: string }) =>
    post<LoginVO>('/auth/register', payload),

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
}

/** 新建记录的入参：只有这四个字段由用户填写 */
export interface MoodRecordCreatePayload {
  recordDate: string
  emotionId: number
  emotionWord?: string
  slot?: MoodSlot
  intensity: number
  note?: string
}

export const recordApi = {
  list: (page = 1, size = 20) =>
    get<PageResult<MoodRecordVO>>('/mood-records', { page, size }),

  recent: (days = 30) => get<MoodRecordVO[]>('/mood-records/recent', { days }),

  create: (payload: MoodRecordCreatePayload) => post<MoodRecordVO>('/mood-records', payload),

  remove: (id: number) => del<void>(`/mood-records/${id}`)
}
