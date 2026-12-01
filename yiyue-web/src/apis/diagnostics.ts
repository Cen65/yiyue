import { api } from '../utils/request'
export interface Diagnostics {
  poolActive: number
  poolIdle: number
  poolWaiting: number
  poolTotal: number
  database: {
    activeConnections: number
    idleTransactions: number
    lockWaiters: number
    deadlocks: number
  }
  mapperTimings: {
    statementId: string
    calls: number
    failures: number
    slowCalls: number
    meanMillis: number
    maxMillis: number
  }[]
  sampledAt: string
}
export const diagnosticsApi = { snapshot: () => api<Diagnostics>('/admin/diagnostics') }
