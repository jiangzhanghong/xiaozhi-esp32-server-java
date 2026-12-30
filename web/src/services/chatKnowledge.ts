import { http } from './request'
import api from './api'

export interface ChatFact {
  messageId: string
  text: string
  edge?: { from: string; relation: string; to: string }
}

export interface ChatDocument {
  documentId: string
  name: string
}

export function listFacts(roleId: number, before?: string) {
  return http.getList<ChatFact>(`${api.memory.root}/${roleId}/facts`, { before })
}

export function forgetFact(roleId: number, messageId: string) {
  return http.delete<number>(`${api.memory.root}/${roleId}/facts/${messageId}`)
}

export function listDocuments(roleId: number) {
  return http.getList<ChatDocument>(`${api.memory.root}/${roleId}/documents`)
}

export function addDocument(roleId: number, file: File) {
  const form = new FormData()
  form.append('file', file)
  return http.postMultipart<void>(`${api.memory.root}/${roleId}/documents`, form)
}

export function deleteDocument(roleId: number, documentId: string) {
  return http.delete<number>(`${api.memory.root}/${roleId}/documents/${documentId}`)
}
