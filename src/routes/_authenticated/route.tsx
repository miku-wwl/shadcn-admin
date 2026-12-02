import { createFileRoute, redirect } from '@tanstack/react-router'
import { useAuthStore } from '@/stores/auth-store'
import { AuthenticatedLayout } from '@/components/layout/authenticated-layout'
import { safeRedirect, sessionQuery } from '@/features/auth/api'

export const Route = createFileRoute('/_authenticated')({
  beforeLoad: async ({ context, location }) => {
    const user = await context.queryClient.fetchQuery(sessionQuery())
    if (!user) {
      useAuthStore.getState().auth.reset()
      throw redirect({
        to: '/sign-in',
        search: { redirect: safeRedirect(location.href) },
        replace: true,
      })
    }
    useAuthStore.getState().auth.setUser(user)
    return { user }
  },
  component: AuthenticatedLayout,
})
