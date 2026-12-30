import { http } from './request'
import api from './api'
import type { Message, MessageQueryParams } from '@/types/message'

export type { Message, MessageQueryParams }

/**
 * 查询消息列表
 */
export function queryMessages(params: MessageQueryParams) {
  return http.getPage<Message>(api.message.root, params)
}

/**
 * 删除消息
 */
export function deleteMessage(messageId: number) {
  return http.delete(`${api.message.root}/${messageId}`)
}

export interface DailyUsage {
  date: string
  messages: number
  activeDevices: number
  tokens: number | null
  firstTokenMs: number | null
}

export function queryWeeklyUsage() {
  return http.get<DailyUsage[]>(`${api.message.root}/usage`)
}
