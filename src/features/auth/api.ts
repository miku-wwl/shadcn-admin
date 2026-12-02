import { type QueryClient, queryOptions } from '@tanstack/react-query'
import { useAuthStore, type AuthUser } from '@/stores/auth-store'
import { api, ApiError, resetApiSession } from '@/lib/api-client'

type Credentials = { email: string; password: string }

export const authApi = {
  async login(values: Credentials) {
    return (await api.post<AuthUser>('/auth/login', values)).data
  },
  async logout() {
    await api.post('/auth/logout')
  },
  async register(values: Credentials) {
    await api.post('/auth/register', values)
  },
  async forgot(email: string) {
    await api.post('/auth/forgot-password', { email })
  },
  async verify(email: string, otp: string) {
    await api.post('/auth/otp/verify', { email, otp })
  },
  async resend(email: string) {
    await api.post('/auth/otp/resend', { email })
  },
  async setPassword(
    path: '/auth/reset-password' | '/auth/invitations/accept',
    token: string,
    password: string
  ) {
    await api.post(path, { token, password })
  },
}

export const sessionQuery = () =>
  queryOptions({
    queryKey: ['auth/me'],
    queryFn: async ({ signal }) => {
      try {
        return (await api.get<AuthUser>('/auth/me', { signal })).data
      } catch (error) {
        if (error instanceof ApiError && error.status === 401) return null
        throw error
      }
    },
  })

export const sessionChanges =
  typeof BroadcastChannel === 'function'
    ? new BroadcastChannel('shadcn-admin-session')
    : undefined

export async function setSession(
  client: QueryClient,
  user: AuthUser | null,
  notifyOtherTabs = true
) {
  resetApiSession()
  await client.cancelQueries()
  client.clear()
  useAuthStore.getState().auth.setUser(user)
  client.setQueryData(sessionQuery().queryKey, user)
  if (notifyOtherTabs) sessionChanges?.postMessage(null)
}

const accountPaths = new Set([
  '/sign-in',
  '/sign-in-2',
  '/sign-up',
  '/otp',
  '/forgot-password',
  '/reset-password',
  '/accept-invitation',
])

export function safeRedirect(path?: string) {
  if (
    !path ||
    !path.startsWith('/') ||
    path.startsWith('//') ||
    path.includes('\\')
  )
    return '/'
  try {
    const url = new URL(path, window.location.origin)
    const pathname = decodeURIComponent(url.pathname)
    if (
      url.origin !== window.location.origin ||
      /^\/\//.test(pathname) ||
      pathname.includes('\\') ||
      accountPaths.has(pathname.replace(/\/$/, ''))
    )
      return '/'
    return url.pathname + url.search + url.hash
  } catch {
    return '/'
  }
}
