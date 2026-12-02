import {
  apiReply,
  renderWithQuery as render,
  testAdmin,
} from '@/test-utils/api'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { type RenderResult } from 'vitest-browser-react'
import { type Locator, userEvent } from 'vitest/browser'
import { useAuthStore } from '@/stores/auth-store'
import { api, ApiError } from '@/lib/api-client'
import { UserAuthForm } from './user-auth-form'

const FORM_MESSAGES = {
  emailEmpty: 'Please enter your email.',
  passwordEmpty: 'Please enter your password.',
  passwordShort: 'Password must be at least 7 characters long.',
} as const

const navigate = vi.fn()
vi.mock('@tanstack/react-router', async (importOriginal) => {
  const actual = await importOriginal<typeof import('@tanstack/react-router')>()
  return {
    ...actual,
    useNavigate: () => navigate,
    Link: ({
      children,
      to,
      className,
      ...rest
    }: {
      children?: React.ReactNode
      to: string
      className?: string
    }) => (
      <a href={to} className={className} {...rest}>
        {children}
      </a>
    ),
  }
})

describe('UserAuthForm', () => {
  beforeEach(() => {
    vi.restoreAllMocks()
    navigate.mockClear()
    useAuthStore.getState().auth.reset()
    vi.spyOn(api, 'post').mockResolvedValue(apiReply(testAdmin))
    vi.spyOn(api, 'get').mockResolvedValue(
      apiReply({ headerName: 'X-CSRF-TOKEN', token: 'test' })
    )
  })

  describe('Rendering without redirectTo', () => {
    let screen: RenderResult
    let emailInput: Locator
    let passwordInput: Locator
    let signInButton: Locator
    let forgotPasswordLink: Locator

    beforeEach(async () => {
      screen = await render(<UserAuthForm />)
      emailInput = screen.getByRole('textbox', { name: /^Email$/i })
      passwordInput = screen.getByLabelText(/^Password$/i)
      signInButton = screen.getByRole('button', { name: /^Sign in$/i })
      forgotPasswordLink = screen.getByText(/^Forgot password\?$/i)
    })

    it('renders fields, submit button, and forgot password link', async () => {
      await expect.element(emailInput).toBeInTheDocument()
      await expect.element(passwordInput).toBeInTheDocument()
      await expect.element(signInButton).toBeInTheDocument()
      await expect.element(forgotPasswordLink).toBeInTheDocument()
    })

    it('shows validation messages when submitting empty form', async () => {
      await userEvent.click(signInButton)

      await expect
        .element(screen.getByText(FORM_MESSAGES.emailEmpty))
        .toBeInTheDocument()
      await expect
        .element(screen.getByText(FORM_MESSAGES.passwordEmpty))
        .toBeInTheDocument()
    })

    it('authenticates and navigates to default route on success', async () => {
      await userEvent.fill(emailInput, 'a@b.com')
      await userEvent.fill(passwordInput, '1234567')

      await userEvent.click(signInButton)

      await vi.waitFor(() =>
        expect(api.post).toHaveBeenCalledWith('/auth/login', {
          email: 'a@b.com',
          password: '1234567',
        })
      )
      await vi.waitFor(() =>
        expect(useAuthStore.getState().auth.user).toEqual(testAdmin)
      )
      await vi.waitFor(() =>
        expect(navigate).toHaveBeenCalledWith({ href: '/', replace: true })
      )
    })
  })

  it('navigates to redirectTo when provided', async () => {
    const { getByRole, getByLabelText } = await render(
      <UserAuthForm redirectTo='/settings' />
    )

    await userEvent.fill(getByRole('textbox', { name: /Email/i }), 'a@b.com')
    await userEvent.fill(getByLabelText('Password'), '1234567')

    await userEvent.click(getByRole('button', { name: /Sign in/i }))

    await vi.waitFor(() =>
      expect(useAuthStore.getState().auth.user).toEqual(testAdmin)
    )

    await vi.waitFor(() =>
      expect(navigate).toHaveBeenCalledWith({
        href: '/settings',
        replace: true,
      })
    )
  })

  it('keeps entered values after a rejected login', async () => {
    vi.mocked(api.post).mockRejectedValue(
      new ApiError('Invalid email or password.', 401)
    )
    const screen = await render(<UserAuthForm />)
    const email = screen.getByLabelText(/^Email$/i)
    await userEvent.fill(email, 'a@b.com')
    await userEvent.fill(screen.getByLabelText(/^Password$/i), '1234567')
    await userEvent.click(screen.getByRole('button', { name: /^Sign in$/i }))
    await expect
      .element(screen.getByRole('alert'))
      .toHaveTextContent('Invalid email or password.')
    await expect.element(email).toHaveValue('a@b.com')
    expect(navigate).not.toHaveBeenCalled()
    expect(useAuthStore.getState().auth.user).toBeNull()
  })
})
