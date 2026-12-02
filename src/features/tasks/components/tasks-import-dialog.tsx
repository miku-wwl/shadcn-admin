import { z } from 'zod'
import { useForm } from 'react-hook-form'
import { zodResolver } from '@hookform/resolvers/zod'
import { toast } from 'sonner'
import { applyFormError } from '@/lib/api-client'
import { Button } from '@/components/ui/button'
import {
  Dialog,
  DialogClose,
  DialogContent,
  DialogDescription,
  DialogFooter,
  DialogHeader,
  DialogTitle,
} from '@/components/ui/dialog'
import {
  Form,
  FormControl,
  FormField,
  FormItem,
  FormLabel,
  FormMessage,
} from '@/components/ui/form'
import { Input } from '@/components/ui/input'
import { FormServerError } from '@/components/form-server-error'
import { tasksApi, useTaskMutation } from '../api'

const formSchema = z.object({
  file: z
    .instanceof(FileList)
    .refine((files) => files.length > 0, {
      message: 'Please upload a file.',
    })
    .refine(
      (files) => !!files?.[0]?.name.toLowerCase().endsWith('.csv'),
      'Please upload csv format.'
    )
    .refine(
      (files) => files[0]?.size <= 2 * 1024 * 1024,
      'The CSV file must be at most 2 MB.'
    ),
})

type TaskImportDialogProps = {
  open: boolean
  onOpenChange: (open: boolean) => void
}

export function TasksImportDialog({
  open,
  onOpenChange,
}: TaskImportDialogProps) {
  const form = useForm<z.infer<typeof formSchema>>({
    resolver: zodResolver(formSchema),
    defaultValues: { file: undefined },
  })

  const fileRef = form.register('file')

  const mutation = useTaskMutation(tasksApi.import)
  const pending = form.formState.isSubmitting

  async function onSubmit({ file }: z.infer<typeof formSchema>) {
    try {
      const { imported } = await mutation.mutateAsync(file[0])
      toast.success(`Imported ${imported} task(s)`)
      form.reset()
      onOpenChange(false)
    } catch (error) {
      applyFormError(form, error)
    }
  }

  return (
    <Dialog
      open={open}
      onOpenChange={(val) => {
        if (pending) return
        onOpenChange(val)
        form.reset()
      }}
    >
      <DialogContent className='gap-2 sm:max-w-sm'>
        <DialogHeader className='text-start'>
          <DialogTitle>Import Tasks</DialogTitle>
          <DialogDescription>
            Include title, status, label and priority columns. The id column is
            optional.
          </DialogDescription>
        </DialogHeader>
        <Form {...form}>
          <form id='task-import-form' onSubmit={form.handleSubmit(onSubmit)}>
            <FormField
              control={form.control}
              name='file'
              render={() => (
                <FormItem className='my-2'>
                  <FormLabel>File</FormLabel>
                  <FormControl>
                    <Input
                      type='file'
                      accept='.csv,text/csv'
                      {...fileRef}
                      className='h-8 py-0'
                    />
                  </FormControl>
                  <FormMessage />
                </FormItem>
              )}
            />
            <FormServerError
              message={form.formState.errors.root?.server?.message}
            />
          </form>
        </Form>
        <DialogFooter className='gap-2'>
          <DialogClose asChild>
            <Button variant='outline' disabled={pending}>
              Close
            </Button>
          </DialogClose>
          <Button type='submit' form='task-import-form' disabled={pending}>
            {pending ? 'Importing…' : 'Import'}
          </Button>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  )
}
