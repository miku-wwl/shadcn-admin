import { useState } from 'react'
import { useQueryClient } from '@tanstack/react-query'
import { useNavigate, useLocation } from '@tanstack/react-router'
import { toast } from 'sonner'
import { ApiError, errorMessage } from '@/lib/api-client'
import { ConfirmDialog } from '@/components/confirm-dialog'
import { authApi, safeRedirect, setSession } from '@/features/auth/api'

interface SignOutDialogProps {
  open: boolean
  onOpenChange: (open: boolean) => void
}

export function SignOutDialog({ open, onOpenChange }: SignOutDialogProps) {
  const navigate = useNavigate()
  const location = useLocation()
  const client = useQueryClient()
  const [pending, setPending] = useState(false)

  async function handleSignOut() {
    setPending(true)
    try {
      const signedOut = await authApi.logout().then(
        () => true,
        (error: unknown) => {
          if (!(error instanceof ApiError) || error.status !== 401) throw error
          return false
        }
      )
      await setSession(client, null, signedOut)
      onOpenChange(false)
      await navigate({
        to: '/sign-in',
        search: { redirect: safeRedirect(location.href) },
        replace: true,
      })
    } catch (error) {
      toast.error(errorMessage(error))
    } finally {
      setPending(false)
    }
  }

  return (
    <ConfirmDialog
      open={open}
      onOpenChange={(state) => !pending && onOpenChange(state)}
      isLoading={pending}
      title='Sign out'
      desc='Are you sure you want to sign out? You will need to sign in again to access your account.'
      confirmText='Sign out'
      destructive
      handleConfirm={handleSignOut}
      className='sm:max-w-sm'
    />
  )
}
