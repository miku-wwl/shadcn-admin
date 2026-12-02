import { AxiosError, type AxiosResponse } from 'axios'
import { afterEach, expect, test, vi } from 'vitest'
import { useAuthStore } from '@/stores/auth-store'
import { api, onSessionExpired, resetApiSession } from './api-client'

const defaultAdapter = api.defaults.adapter

afterEach(() => {
  api.defaults.adapter = defaultAdapter
  useAuthStore.getState().auth.reset()
  onSessionExpired(() => undefined)
  resetApiSession()
})

test('a one-time CSRF retry retains the account expected by the original request', async () => {
  useAuthStore.getState().auth.setUser({
    id: 'current-account',
    username: 'account',
    firstName: 'Test',
    lastName: 'Account',
    email: 'test@example.invalid',
    role: 'cashier',
  })
  let tokens = 0
  const writes: string[][] = []
  api.defaults.adapter = async (config) => {
    const response = {
      config,
      headers: {},
      status: 200,
      statusText: 'OK',
      data: {},
    }
    if (config.url === '/auth/csrf') {
      return {
        ...response,
        data: { headerName: 'X-CSRF-TOKEN', token: `token-${++tokens}` },
      }
    }
    writes.push([
      String(config.headers.get('X-Expected-Account')),
      String(config.headers.get('X-CSRF-TOKEN')),
    ])
    if (writes.length === 1) {
      throw new AxiosError('Forbidden', 'ERR_BAD_REQUEST', config, undefined, {
        ...response,
        status: 403,
        data: { detail: 'Refresh the security token and try again.' },
      })
    }
    return response
  }
  await api.put('/settings/display', { items: ['home'] })
  expect(writes).toEqual([
    ['current-account', 'token-1'],
    ['current-account', 'token-2'],
  ])
})

test('an in-flight response from a previous session cannot replace current data', async () => {
  const expired = vi.fn()
  onSessionExpired(expired)
  let receive: () => void = () => undefined
  let signalAccepted: () => void = () => undefined
  const accepted = new Promise<void>((resolve) => {
    signalAccepted = resolve
  })
  api.defaults.adapter = (config) =>
    new Promise<AxiosResponse>((resolve) => {
      receive = () =>
        resolve({
          config,
          headers: {},
          status: 200,
          statusText: 'OK',
          data: { items: ['home'] },
        })
      signalAccepted()
    })
  const request = api.get('/settings/display')
  await accepted
  resetApiSession()
  receive()
  await expect(request).rejects.toMatchObject({ status: 401 })
  expect(expired).not.toHaveBeenCalled()
})
