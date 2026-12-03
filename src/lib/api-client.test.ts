import { AxiosError, type AxiosResponse } from 'axios'
import { afterEach, expect, test, vi } from 'vitest'
import { useAuthStore } from '@/stores/auth-store'
import {
  api,
  errorMessage,
  onSessionExpired,
  resetApiSession,
} from './api-client'

const defaultAdapter = api.defaults.adapter

afterEach(() => {
  api.defaults.adapter = defaultAdapter
  useAuthStore.getState().auth.reset()
  onSessionExpired(() => undefined)
  resetApiSession()
})

test.each([
  {
    name: 'a server detail',
    data: { detail: 'Validation failed' },
    message: 'Validation failed',
    userMessage: 'Validation failed',
  },
  {
    name: 'a field error',
    data: {
      detail: 'Enter a valid email',
      errors: { email: 'Invalid address' },
    },
    message: 'Enter a valid email',
    userMessage: 'email: Invalid address',
  },
  {
    name: 'an empty detail',
    data: { detail: '' },
    message: 'The request could not be completed.',
    userMessage: 'The request could not be completed.',
  },
  {
    name: 'a missing detail',
    data: {},
    message: 'The request could not be completed.',
    userMessage: 'The request could not be completed.',
  },
])('maps an API problem with $name', async ({ data, message, userMessage }) => {
  api.defaults.adapter = async (config) => {
    throw new AxiosError('HTTP error', 'ERR_BAD_REQUEST', config, undefined, {
      config,
      data,
      headers: {},
      status: 422,
      statusText: 'Unprocessable Content',
    })
  }

  const failure = await api.get('/auth/me').catch((error: unknown) => error)
  expect(failure).toMatchObject({
    name: 'ApiError',
    status: 422,
    message,
    fields: data.errors ?? {},
  })
  expect(errorMessage(failure)).toBe(userMessage)
})

test.each([
  {
    name: 'a network failure',
    cause: new AxiosError('Network internals', 'ERR_NETWORK'),
    message: 'The server is unavailable. Try again.',
  },
  {
    name: 'an unknown transport failure',
    cause: new Error('Transport internals'),
    message: 'The request could not be completed.',
  },
])('provides a safe message for $name', async ({ cause, message }) => {
  api.defaults.adapter = async () => {
    throw cause
  }
  await expect(api.get('/auth/me')).rejects.toMatchObject({
    name: 'ApiError',
    status: 0,
    message,
  })
})

test('a 204 response completes successfully', async () => {
  api.defaults.adapter = async (config) => {
    if (config.url === '/auth/csrf') {
      return {
        config,
        headers: {},
        status: 200,
        statusText: 'OK',
        data: { headerName: 'X-CSRF-TOKEN', token: 'test-token' },
      }
    }
    expect(config.headers.get('X-CSRF-TOKEN')).toBe('test-token')
    return {
      config,
      headers: {},
      status: 204,
      statusText: 'No Content',
      data: '',
    }
  }
  await expect(api.delete('/tasks/1')).resolves.toMatchObject({ status: 204 })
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
