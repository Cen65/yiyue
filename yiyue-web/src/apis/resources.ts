import { api } from '../utils/request'
import type { MpPage } from '../types'
export interface Downtime {
  id: number
  startAt: string
  endAt: string
  reason: string
  status: string
}
export interface Resource {
  id: number
  campusId: number
  kind: string
  name: string
  enabled: boolean
}
export const resourcesApi = {
  downtime: (id: number, page: number) =>
    api<MpPage<Downtime>>(`/admin/resources/${id}/downtime?page=${page}`),
  addDowntime: (id: number, body: Omit<Downtime, 'id' | 'status'>) =>
    api(`/admin/resources/${id}/downtime`, 'POST', body),
  cancelDowntime: (id: number, entry: number) =>
    api(`/admin/resources/${id}/downtime/${entry}/cancel`, 'POST', {}),
  list: () => api<Resource[]>('/resources'),
  save: (id: number | null, body: Omit<Resource, 'id'>) =>
    api<Resource>(
      `/admin/resources${id === null ? '' : '/' + id}`,
      id === null ? 'POST' : 'PUT',
      body,
    ),
  assigned: (id: number) => api<Resource[]>(`/schedules/${id}/resources`),
}
