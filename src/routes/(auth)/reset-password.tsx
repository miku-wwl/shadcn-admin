import { createFileRoute } from '@tanstack/react-router'
import { SetPassword } from '@/features/auth/set-password'

export const Route = createFileRoute('/(auth)/reset-password')({
  component: SetPassword,
})
