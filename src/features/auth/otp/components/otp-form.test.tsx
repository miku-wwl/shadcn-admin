import { apiReply } from '@/test-utils/api'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { render, type RenderResult } from 'vitest-browser-react'
import { type Locator, userEvent } from 'vitest/browser'
import { api } from '@/lib/api-client'
import { OtpForm } from './otp-form'

const navigate = vi.fn()

vi.mock('@tanstack/react-router', async (orig) => {
  const actual = await orig<typeof import('@tanstack/react-router')>()
  return { ...actual, useNavigate: () => navigate }
})

describe('OtpForm', () => {
  let screen: RenderResult
  let otpInput: Locator
  let verifyButton: Locator

  beforeEach(async () => {
    vi.restoreAllMocks()
    navigate.mockClear()
    vi.spyOn(api, 'post').mockResolvedValue(apiReply(undefined))

    screen = await render(<OtpForm />)
    otpInput = screen.getByLabelText(/^One-Time Password$/i)
    verifyButton = screen.getByRole('button', { name: /^Verify$/i })
  })

  it('disables Verify until 6 digits are entered', async () => {
    await expect.element(verifyButton).toBeDisabled()

    await userEvent.fill(otpInput, '12345')
    await expect.element(verifyButton).toBeDisabled()

    await userEvent.fill(otpInput, '123456')
    await expect.element(verifyButton).toBeEnabled()
  })

  it('verifies the code through the API before routing to sign-in', async () => {
    await userEvent.fill(screen.getByLabelText(/^Email$/i), 'a@example.com')
    await userEvent.fill(otpInput, '123456')
    await userEvent.click(verifyButton)

    await vi.waitFor(() =>
      expect(api.post).toHaveBeenCalledWith('/auth/otp/verify', {
        email: 'a@example.com',
        otp: '123456',
      })
    )
    await vi.waitFor(() =>
      expect(navigate).toHaveBeenCalledWith({ to: '/sign-in' })
    )
  })

  it('requests a new code for the submitted address', async () => {
    await userEvent.fill(screen.getByLabelText(/^Email$/i), 'a@example.com')
    await userEvent.click(screen.getByRole('button', { name: /resend/i }))
    await vi.waitFor(() =>
      expect(api.post).toHaveBeenCalledWith('/auth/otp/resend', {
        email: 'a@example.com',
      })
    )
  })
})
