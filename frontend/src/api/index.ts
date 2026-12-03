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

export interface MoodRecordVO {
  id: number
  recordDate: string
  moodScore: number
  intensity: number
  note?: string
}

export const recordApi = {
  list: (page = 1, size = 20) =>
    get<PageResult<MoodRecordVO>>('/mood-records', { page, size }),

  create: (payload: Omit<MoodRecordVO, 'id'>) => post<MoodRecordVO>('/mood-records', payload),

  remove: (id: number) => del<void>(`/mood-records/${id}`)
}
