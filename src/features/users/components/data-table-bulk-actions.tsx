import { useState } from 'react'
import { type Table } from '@tanstack/react-table'
import { Trash2, UserX, UserCheck, Mail } from 'lucide-react'
import { toast } from 'sonner'
import { errorMessage } from '@/lib/api-client'
import { Button } from '@/components/ui/button'
import {
  Tooltip,
  TooltipContent,
  TooltipTrigger,
} from '@/components/ui/tooltip'
import { DataTableBulkActions as BulkActionsToolbar } from '@/components/data-table'
import { usersApi, useUserMutation } from '../api'
import { type User } from '../data/schema'
import { UsersMultiDeleteDialog } from './users-multi-delete-dialog'

type DataTableBulkActionsProps<TData> = {
  table: Table<TData>
}

export function DataTableBulkActions<TData>({
  table,
}: DataTableBulkActionsProps<TData>) {
  const [showDeleteConfirm, setShowDeleteConfirm] = useState(false)
  const selectedRows = table.getFilteredSelectedRowModel().rows

  const selectedUsers = selectedRows.map((row) => row.original as User)
  const ids = selectedUsers.map((user) => user.id)
  const statusMutation = useUserMutation(usersApi.bulkStatus)
  const inviteMutation = useUserMutation(usersApi.bulkInvite)
  const busy =
    statusMutation.isPending || inviteMutation.isPending || ids.length > 100
  const canInvite = selectedUsers.every((user) => user.invitationEligible)

  async function handleBulkStatusChange(status: 'active' | 'inactive') {
    try {
      await statusMutation.mutateAsync({ ids, status })
      table.resetRowSelection()
      toast.success(
        status === 'active' ? 'Users activated' : 'Users deactivated'
      )
    } catch (error) {
      toast.error(errorMessage(error))
    }
  }

  async function handleBulkInvite() {
    try {
      await inviteMutation.mutateAsync(ids)
      table.resetRowSelection()
      toast.success('Invitations queued for email delivery')
    } catch (error) {
      toast.error(errorMessage(error))
    }
  }

  return (
    <>
      <BulkActionsToolbar table={table} entityName='user'>
        {ids.length > 100 && (
          <span className='text-xs text-muted-foreground'>
            Select at most 100 users.
          </span>
        )}
        <Tooltip>
          <TooltipTrigger asChild>
            <Button
              variant='outline'
              size='icon'
              disabled={busy || !canInvite}
              onClick={handleBulkInvite}
              className='size-8'
              aria-label='Invite selected users'
              title='Invite selected users'
            >
              <Mail />
              <span className='sr-only'>Invite selected users</span>
            </Button>
          </TooltipTrigger>
          <TooltipContent>
            <p>Invite selected users</p>
          </TooltipContent>
        </Tooltip>

        <Tooltip>
          <TooltipTrigger asChild>
            <Button
              variant='outline'
              size='icon'
              disabled={busy}
              onClick={() => handleBulkStatusChange('active')}
              className='size-8'
              aria-label='Activate selected users'
              title='Activate selected users'
            >
              <UserCheck />
              <span className='sr-only'>Activate selected users</span>
            </Button>
          </TooltipTrigger>
          <TooltipContent>
            <p>Activate selected users</p>
          </TooltipContent>
        </Tooltip>

        <Tooltip>
          <TooltipTrigger asChild>
            <Button
              variant='outline'
              size='icon'
              disabled={busy}
              onClick={() => handleBulkStatusChange('inactive')}
              className='size-8'
              aria-label='Deactivate selected users'
              title='Deactivate selected users'
            >
              <UserX />
              <span className='sr-only'>Deactivate selected users</span>
            </Button>
          </TooltipTrigger>
          <TooltipContent>
            <p>Deactivate selected users</p>
          </TooltipContent>
        </Tooltip>

        <Tooltip>
          <TooltipTrigger asChild>
            <Button
              variant='destructive'
              size='icon'
              disabled={busy}
              onClick={() => setShowDeleteConfirm(true)}
              className='size-8'
              aria-label='Delete selected users'
              title='Delete selected users'
            >
              <Trash2 />
              <span className='sr-only'>Delete selected users</span>
            </Button>
          </TooltipTrigger>
          <TooltipContent>
            <p>Delete selected users</p>
          </TooltipContent>
        </Tooltip>
      </BulkActionsToolbar>

      <UsersMultiDeleteDialog
        table={table}
        open={showDeleteConfirm}
        onOpenChange={setShowDeleteConfirm}
      />
    </>
  )
}
