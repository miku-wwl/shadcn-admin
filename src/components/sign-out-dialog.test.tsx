import {
  apiReply,
  renderWithQuery as render,
  testAdmin,
} from '@/test-utils/api'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { userEvent } from 'vitest/browser'
import { useAuthStore } from '@/stores/auth-store'
import { api } from '@/lib/api-client'
import { SignOutDialog } from './sign-out-dialog'

const navigate = vi.fn()
const MOCK_HREF = '/tasks?page=2'

vi.mock('@tanstack/react-router', async (importOriginal) => {
  const actual = await importOriginal<typeof import('@tanstack/react-router')>()
  return {
    ...actual,
    useNavigate: () => navigate,
    useLocation: () => ({ href: MOCK_HREF }),
  }
})

describe('SignOutDialog', () => {
  beforeEach(() => {
    vi.restoreAllMocks()
    navigate.mockClear()
    useAuthStore.getState().auth.setUser(testAdmin)
    vi.spyOn(api, 'post').mockResolvedValue(apiReply(undefined))
    vi.spyOn(api, 'get').mockResolvedValue(
      apiReply({ headerName: 'X-CSRF-TOKEN', token: 'test' })
    )
  })

  it('invalidates the session and navigates back with an internal redirect', async () => {
    const { getByRole } = await render(
      <SignOutDialog open onOpenChange={vi.fn()} />
    )

    await userEvent.click(getByRole('button', { name: /^Sign out$/i }))

    await vi.waitFor(() =>
      expect(api.post).toHaveBeenCalledWith('/auth/logout')
    )
    await vi.waitFor(() => expect(useAuthStore.getState().auth.user).toBeNull())
    expect(navigate).toHaveBeenCalledWith({
      to: '/sign-in',
      search: { redirect: MOCK_HREF },
      replace: true,
    })
  })

  it('leaves the session and location unchanged when Cancel is clicked', async () => {
    const { getByRole } = await render(
      <SignOutDialog open onOpenChange={vi.fn()} />
    )

    await userEvent.click(getByRole('button', { name: /^Cancel$/i }))

    expect(api.post).not.toHaveBeenCalled()
    expect(useAuthStore.getState().auth.user).toEqual(testAdmin)
    expect(navigate).not.toHaveBeenCalled()
  })
})
