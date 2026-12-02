import type { ReactElement } from 'react'
import { AxiosHeaders, type AxiosResponse } from 'axios'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { render } from 'vitest-browser-react'
import type { AuthUser } from '@/stores/auth-store'

export const testAdmin: AuthUser = {
  id: 'test-superadmin',
  firstName: 'Test',
  lastName: 'Administrator',
  username: 'test-admin',
  email: 'admin@example.invalid',
  role: 'superadmin',
}

export function renderWithQuery(element: ReactElement) {
  const client = new QueryClient({
    defaultOptions: { queries: { retry: false } },
  })
  return render(
    <QueryClientProvider client={client}>{element}</QueryClientProvider>
  )
}

export function apiReply<T>(data: T): AxiosResponse<T> {
  return {
    data,
    status: 200,
    statusText: 'OK',
    headers: {},
    config: { headers: new AxiosHeaders() },
  }
}
