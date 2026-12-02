import { useState } from 'react'
import { z } from 'zod'
import { useForm } from 'react-hook-form'
import { zodResolver } from '@hookform/resolvers/zod'
import { Link, useNavigate } from '@tanstack/react-router'
import { toast } from 'sonner'
import { applyFormError } from '@/lib/api-client'
import { Button } from '@/components/ui/button'
import {
  Card,
  CardContent,
  CardDescription,
  CardHeader,
  CardTitle,
} from '@/components/ui/card'
import {
  Form,
  FormControl,
  FormField,
  FormItem,
  FormLabel,
  FormMessage,
} from '@/components/ui/form'
import { FormServerError } from '@/components/form-server-error'
import { PasswordInput } from '@/components/password-input'
import { authApi } from './api'
import { AuthLayout } from './auth-layout'

const schema = z
  .object({
    password: z.string().min(12, 'Use at least 12 characters.'),
    confirmation: z.string(),
  })
  .refine(({ password, confirmation }) => password === confirmation, {
    message: 'Passwords must match.',
    path: ['confirmation'],
  })

export function SetPassword({ invitation = false }: { invitation?: boolean }) {
  const navigate = useNavigate()
  const [token] = useState(() =>
    new URLSearchParams(window.location.hash.slice(1)).get('token')
  )
  const form = useForm<z.infer<typeof schema>>({
    resolver: zodResolver(schema),
    defaultValues: { password: '', confirmation: '' },
  })

  async function submit({ password }: z.infer<typeof schema>) {
    if (!token) return
    try {
      await authApi.setPassword(
        invitation ? '/auth/invitations/accept' : '/auth/reset-password',
        token,
        password
      )
      toast.success(
        invitation
          ? 'Invitation accepted. Sign in to continue.'
          : 'Password updated. Sign in to continue.'
      )
      void navigate({ to: '/sign-in', replace: true })
    } catch (error) {
      applyFormError(form, error)
    }
  }

  return (
    <AuthLayout>
      <Card className='max-w-sm gap-4 sm:min-w-sm'>
        <CardHeader>
          <CardTitle className='text-lg tracking-tight'>
            {invitation ? 'Accept invitation' : 'Reset password'}
          </CardTitle>
          <CardDescription>
            {token
              ? 'Choose and confirm a new password.'
              : 'Open the complete link from your email.'}
          </CardDescription>
        </CardHeader>
        <CardContent>
          {token ? (
            <Form {...form}>
              <form className='grid gap-3' onSubmit={form.handleSubmit(submit)}>
                {(['password', 'confirmation'] as const).map((name) => (
                  <FormField
                    key={name}
                    control={form.control}
                    name={name}
                    render={({ field }) => (
                      <FormItem>
                        <FormLabel>
                          {name === 'password'
                            ? 'New password'
                            : 'Confirm password'}
                        </FormLabel>
                        <FormControl>
                          <PasswordInput
                            autoComplete='new-password'
                            {...field}
                          />
                        </FormControl>
                        <FormMessage />
                      </FormItem>
                    )}
                  />
                ))}
                <FormServerError
                  message={form.formState.errors.root?.server?.message}
                />
                <Button disabled={form.formState.isSubmitting}>
                  {form.formState.isSubmitting ? 'Saving…' : 'Set password'}
                </Button>
              </form>
            </Form>
          ) : (
            <Link to='/sign-in' className='text-sm underline'>
              Back to sign in
            </Link>
          )}
        </CardContent>
      </Card>
    </AuthLayout>
  )
}
