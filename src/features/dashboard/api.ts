import { useQuery } from '@tanstack/react-query'
import { api } from '@/lib/api-client'

type Period = { demo: boolean; from: string; to: string }
export type RevenuePoint = { name: string; total: number }
export type Sale = {
  id: string
  customerName: string
  customerEmail: string
  amount: number
  soldAt: string
}
export type TrafficPoint = { name: string; clicks: number; visitors: number }

type Overview = Period & {
  revenue: number
  subscriptions: number
  sales: number
  activeNow: number
  monthlyRevenue: RevenuePoint[]
  recentSales: Sale[]
}

type Breakdown = { name: string; value: number }

type Analytics = Period & {
  clicks: number
  uniqueVisitors: number
  bounceRate: number | null
  averageSessionSeconds: number | null
  traffic: TrafficPoint[]
  referrers: Breakdown[]
  devices: Breakdown[]
}

export function useOverview() {
  return useQuery({
    queryKey: ['dashboard', 'overview'],
    queryFn: async ({ signal }) =>
      (await api.get<Overview>('/dashboard/overview', { signal })).data,
  })
}

export function useAnalytics() {
  return useQuery({
    queryKey: ['dashboard', 'analytics'],
    queryFn: async ({ signal }) =>
      (await api.get<Analytics>('/dashboard/analytics', { signal })).data,
  })
}
