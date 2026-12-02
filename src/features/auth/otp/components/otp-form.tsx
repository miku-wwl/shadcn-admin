import { useState } from 'react'
import { z } from 'zod'
import { useForm } from 'react-hook-form'
import { zodResolver } from '@hookform/resolvers/zod'
import { useNavigate } from '@tanstack/react-router'
import { toast } from 'sonner'
import { applyFormError } from '@/lib/api-client'
import { cn } from '@/lib/utils'
import { Button } from '@/components/ui/button'
import {
  Form,
  FormControl,
  FormField,
  FormItem,
  FormLabel,
  FormMessage,
} from '@/components/ui/form'
import { Input } from '@/components/ui/input'
import {
  InputOTP,
  InputOTPGroup,
  InputOTPSlot,
  InputOTPSeparator,
} from '@/components/ui/input-otp'
import { FormServerError } from '@/components/form-server-error'
import { authApi } from '../../api'

const formSchema = z.object({
  email: z.email('Enter your email address.'),
  otp: z
    .string()
    .min(6, 'Please enter the 6-digit code.')
    .max(6, 'Please enter the 6-digit code.'),
})

type OtpFormProps = React.HTMLAttributes<HTMLFormElement>

export function OtpForm({ className, ...props }: OtpFormProps) {
  const navigate = useNavigate()
  const [resending, setResending] = useState(false)

  const form = useForm<z.infer<typeof formSchema>>({
    resolver: zodResolver(formSchema),
    defaultValues: { email: '', otp: '' },
  })

  // eslint-disable-next-line react-hooks/incompatible-library
  const otp = form.watch('otp')

  const isLoading = form.formState.isSubmitting

  async function onSubmit(data: z.infer<typeof formSchema>) {
    try {
      await authApi.verify(data.email, data.otp)
      toast.success('Email verified. You can now sign in.')
      void navigate({ to: '/sign-in' })
    } catch (error) {
      applyFormError(form, error)
    }
  }

  async function resend() {
    if (!(await form.trigger('email'))) return
    setResending(true)
    try {
      await authApi.resend(form.getValues('email'))
      toast.success(
        'If the account needs verification, a new code will be sent.'
      )
    } catch (error) {
      applyFormError(form, error)
    } finally {
      setResending(false)
    }
  }

  return (
    <Form {...form}>
      <form
        onSubmit={form.handleSubmit(onSubmit)}
        className={cn('grid gap-2', className)}
        {...props}
      >
        <FormField
          control={form.control}
          name='email'
          render={({ field }) => (
            <FormItem>
              <FormLabel>Email</FormLabel>
              <FormControl>
                <Input type='email' autoComplete='email' {...field} />
              </FormControl>
              <FormMessage />
            </FormItem>
          )}
        />
        <FormField
          control={form.control}
          name='otp'
          render={({ field }) => (
            <FormItem>
              <FormLabel className='sr-only'>One-Time Password</FormLabel>
              <FormControl>
                <InputOTP
                  maxLength={6}
                  {...field}
                  containerClassName='justify-between sm:[&>[data-slot="input-otp-group"]>div]:w-12'
                >
                  <InputOTPGroup>
                    <InputOTPSlot index={0} />
                    <InputOTPSlot index={1} />
                  </InputOTPGroup>
                  <InputOTPSeparator />
                  <InputOTPGroup>
                    <InputOTPSlot index={2} />
                    <InputOTPSlot index={3} />
                  </InputOTPGroup>
                  <InputOTPSeparator />
                  <InputOTPGroup>
                    <InputOTPSlot index={4} />
                    <InputOTPSlot index={5} />
                  </InputOTPGroup>
                </InputOTP>
              </FormControl>
              <FormMessage />
            </FormItem>
          )}
        />
        <FormServerError
          message={form.formState.errors.root?.server?.message}
        />
        <Button
          className='mt-2'
          disabled={otp.length < 6 || isLoading || resending}
        >
          Verify
        </Button>
        <Button
          type='button'
          variant='link'
          disabled={resending || isLoading}
          onClick={() => void resend()}
        >
          {resending ? 'Sending…' : 'Resend a new code'}
        </Button>
      </form>
    </Form>
  )
}
