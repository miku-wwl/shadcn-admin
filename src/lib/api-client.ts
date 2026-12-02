import axios, { type InternalAxiosRequestConfig } from 'axios'
import type { FieldPath, FieldValues, UseFormReturn } from 'react-hook-form'
import { useAuthStore } from '@/stores/auth-store'

type Csrf = { headerName: string; token: string }
type Problem = { detail?: string; errors?: Record<string, string> }
type Request = InternalAxiosRequestConfig & {
  csrfRetried?: boolean
  sessionRevision?: number
}

export class ApiError extends Error {
  constructor(
    message: string,
    readonly status: number,
    readonly fields: Record<string, string> = {}
  ) {
    super(message)
    this.name = 'ApiError'
  }
}

export const api = axios.create({
  baseURL: '/api/v1',
  allowAbsoluteUrls: false,
  timeout: 15_000,
  withCredentials: true,
})

let csrf: Promise<Csrf> | undefined
let onUnauthorized: (() => void) | undefined
let sessionRevision = 0

export function onSessionExpired(handler: () => void) {
  onUnauthorized = handler
}

function getCsrf() {
  if (!csrf) {
    const pending = api
      .get<Csrf>('/auth/csrf')
      .then(({ data }) => data)
      .catch((error: unknown) => {
        if (csrf === pending) csrf = undefined
        throw error
      })
    csrf = pending
  }
  return csrf
}

export function resetApiSession() {
  sessionRevision++
  csrf = undefined
}

function unsafe(method = 'get') {
  return !['get', 'head', 'options'].includes(method.toLowerCase())
}

function checkSession(request?: Request) {
  if (
    request?.sessionRevision !== undefined &&
    request.sessionRevision !== sessionRevision
  ) {
    throw new ApiError('Your session changed. Sign in to continue.', 401)
  }
}

api.interceptors.request.use(async (request: Request) => {
  checkSession(request)
  if (request.sessionRevision === undefined) {
    request.sessionRevision = sessionRevision
    const account = useAuthStore.getState().auth.user?.id
    if (
      account &&
      (!request.url?.startsWith('/auth/') ||
        request.url === '/auth/logout' ||
        request.url === '/auth/me')
    ) {
      request.headers.set('X-Expected-Account', account)
    }
  }
  if (unsafe(request.method)) {
    const { headerName, token } = await getCsrf()
    checkSession(request)
    request.headers.set(headerName, token)
  }
  return request
})

api.interceptors.response.use(
  (response) => {
    checkSession(response.config)
    return response
  },
  async (failure: unknown) => {
    if (failure instanceof ApiError) throw failure
    if (!axios.isAxiosError<Problem>(failure)) {
      throw new ApiError('The request could not be completed.', 0)
    }

    const status = failure.response?.status ?? 0
    const detail = failure.response?.data?.detail
    const request = failure.config as Request | undefined
    checkSession(request)
    if (
      status === 403 &&
      detail === 'Refresh the security token and try again.' &&
      request &&
      !request.csrfRetried
    ) {
      csrf = undefined
      request.csrfRetried = true
      return api.request(request)
    }

    if (status === 401 && request?.url !== '/auth/login') {
      resetApiSession()
      onUnauthorized?.()
    }

    throw new ApiError(
      detail ||
        (status
          ? 'The request could not be completed.'
          : 'The server is unavailable. Try again.'),
      status,
      failure.response?.data?.errors
    )
  }
)

export function errorMessage(error: unknown) {
  if (!(error instanceof ApiError)) return 'The request could not be completed.'
  const [field, message] = Object.entries(error.fields)[0] ?? []
  return message ? `${field}: ${message}` : error.message
}

export function applyFormError<T extends FieldValues>(
  form: UseFormReturn<T>,
  error: unknown
) {
  if (error instanceof ApiError) {
    for (const [field, message] of Object.entries(error.fields)) {
      form.setError(field as FieldPath<T>, { message })
    }
  }
  form.setError('root.server', { message: errorMessage(error) })
}

export async function downloadCsv(
  path: string,
  filename: string,
  params?: object
) {
  const { data } = await api.get<Blob>(path, { params, responseType: 'blob' })
  const url = URL.createObjectURL(data)
  const link = document.createElement('a')
  link.href = url
  link.download = filename
  link.click()
  setTimeout(() => URL.revokeObjectURL(url), 1000)
}
