import { QueryClient } from '@tanstack/react-query'
import { apiReply, testAdmin } from '@/test-utils/api'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { api } from '@/lib/api-client'
import { sessionQuery } from '@/features/auth/api'

async function importAuthStore() {
  return (await import('./auth-store')).useAuthStore
}

describe('useAuthStore', () => {
  beforeEach(() => vi.resetModules())

  it('starts without an authenticated user', async () => {
    const store = await importAuthStore()
    expect(store.getState().auth.user).toBeNull()
  })

  it('does not write the identity to browser storage or cookies', async () => {
    const store = await importAuthStore()
    const before = [localStorage.length, sessionStorage.length, document.cookie]
    store.getState().auth.setUser(testAdmin)
    expect([
      localStorage.length,
      sessionStorage.length,
      document.cookie,
    ]).toEqual(before)
    expect(store.getState().auth).not.toHaveProperty('accessToken')
  })

  it('restores a fresh session from the server', async () => {
    const request = vi
      .spyOn(api, 'get')
      .mockResolvedValueOnce(apiReply(testAdmin))
    const client = new QueryClient({
      defaultOptions: { queries: { retry: false } },
    })
    expect(await client.fetchQuery(sessionQuery())).toEqual(testAdmin)
    expect(request).toHaveBeenCalledWith('/auth/me', {
      signal: expect.any(AbortSignal),
    })
    request.mockRestore()
  })

  it('updates the signed-in user via setUser', async () => {
    const store = await importAuthStore()
    store.getState().auth.setUser(testAdmin)
    expect(store.getState().auth.user).toEqual(testAdmin)
  })

  it('clears the identity on logout', async () => {
    const store = await importAuthStore()
    store.getState().auth.setUser(testAdmin)
    store.getState().auth.reset()
    expect(store.getState().auth.user).toBeNull()
  })
})
