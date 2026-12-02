import { errorMessage } from '@/lib/api-client'
import { Button } from '@/components/ui/button'

export function RequestState({
  pending,
  error,
  retry,
}: {
  pending?: boolean
  error?: unknown
  retry?: () => void
}) {
  if (pending)
    return (
      <p role='status' className='text-sm text-muted-foreground'>
        Loading…
      </p>
    )
  if (!error) return null
  return (
    <div
      role='alert'
      className='flex items-center gap-2 text-sm text-destructive'
    >
      <span>{errorMessage(error)}</span>
      {retry && (
        <Button type='button' size='sm' variant='outline' onClick={retry}>
          Retry
        </Button>
      )}
    </div>
  )
}
