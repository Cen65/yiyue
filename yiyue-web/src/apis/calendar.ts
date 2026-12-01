import { api } from '../utils/request'
import type { Schedule, MpPage } from '../types'
export interface ResourceBooking {
  id: number
  resourceId: number
  name: string
  kind: string
  campusId: number
  scheduleId: number
  doctorId: number
  startAt: string
  endAt: string
  status: string
}
export const calendarApi = {
  schedules: (query: Record<string, string>) =>
    api<MpPage<Schedule>>(`/admin/schedule-calendar?${new URLSearchParams(query)}`),
  resources: (query: Record<string, string>) =>
    api<MpPage<ResourceBooking>>(`/admin/resource-calendar?${new URLSearchParams(query)}`),
}
