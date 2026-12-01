import type { MpPage } from '../types'
import { api } from '../utils/request'
export interface Task {
  id: number
  kind: string
  status: string
  attempts: number
  lastError: string | null
  createdAt: string
}
export interface Audit {
  id: number
  actorId: number
  action: string
  targetId: number
  createdAt: string
}
export const tasksApi = {
  list: (kind: string, page: number, taskId?: string) =>
    api<MpPage<Task>>(
      `/admin/tasks?${new URLSearchParams({ kind, page: String(page), ...(taskId ? { taskId } : {}) })}`,
    ),
  retry: (kind: string, id: number) => api(`/admin/tasks/${kind}/${id}/retry`, 'POST'),
  history: (kind: string, id: number, page: number) =>
    api<MpPage<Audit>>(`/admin/tasks/${kind}/${id}/history?page=${page}`),
  audit: (query: Record<string, string>) =>
    api<MpPage<Audit>>(`/admin/audit-events?${new URLSearchParams(query)}`),
}
