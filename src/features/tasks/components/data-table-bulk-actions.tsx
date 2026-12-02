import { useState } from 'react'
import { useMutation } from '@tanstack/react-query'
import { type Table } from '@tanstack/react-table'
import { Trash2, CircleArrowUp, ArrowUpDown, Download } from 'lucide-react'
import { toast } from 'sonner'
import { useAuthStore } from '@/stores/auth-store'
import { errorMessage } from '@/lib/api-client'
import { Button } from '@/components/ui/button'
import {
  DropdownMenu,
  DropdownMenuContent,
  DropdownMenuItem,
  DropdownMenuTrigger,
} from '@/components/ui/dropdown-menu'
import {
  Tooltip,
  TooltipContent,
  TooltipTrigger,
} from '@/components/ui/tooltip'
import { DataTableBulkActions as BulkActionsToolbar } from '@/components/data-table'
import { canManageTasks } from '@/features/auth/permissions'
import { tasksApi, useTaskMutation } from '../api'
import { priorities, statuses } from '../data/data'
import { type Task } from '../data/schema'
import { TasksMultiDeleteDialog } from './tasks-multi-delete-dialog'

type DataTableBulkActionsProps<TData> = {
  table: Table<TData>
}

export function DataTableBulkActions<TData>({
  table,
}: DataTableBulkActionsProps<TData>) {
  const [showDeleteConfirm, setShowDeleteConfirm] = useState(false)
  const selectedRows = table.getFilteredSelectedRowModel().rows

  const ids = selectedRows.map((row) => (row.original as Task).id)
  const manage = canManageTasks(useAuthStore((state) => state.auth.user?.role))
  const bulk = useTaskMutation(tasksApi.bulkUpdate)
  const download = useMutation({ mutationFn: tasksApi.export })
  const busy = bulk.isPending || download.isPending || ids.length > 100

  async function handleBulkUpdate(field: 'status' | 'priority', value: string) {
    try {
      await bulk.mutateAsync({ ids, [field]: value })
      table.resetRowSelection()
      toast.success('Tasks updated')
    } catch (error) {
      toast.error(errorMessage(error))
    }
  }

  async function handleBulkExport() {
    try {
      await download.mutateAsync(ids)
      table.resetRowSelection()
      toast.success('Tasks exported')
    } catch (error) {
      toast.error(errorMessage(error))
    }
  }

  return (
    <>
      <BulkActionsToolbar table={table} entityName='task'>
        {ids.length > 100 && (
          <span className='text-xs text-muted-foreground'>
            Select at most 100 tasks.
          </span>
        )}
        {manage && (
          <>
            <DropdownMenu>
              <Tooltip>
                <TooltipTrigger asChild>
                  <DropdownMenuTrigger asChild>
                    <Button
                      variant='outline'
                      size='icon'
                      className='size-8'
                      disabled={busy}
                      aria-label='Update status'
                      title='Update status'
                    >
                      <CircleArrowUp />
                      <span className='sr-only'>Update status</span>
                    </Button>
                  </DropdownMenuTrigger>
                </TooltipTrigger>
                <TooltipContent>
                  <p>Update status</p>
                </TooltipContent>
              </Tooltip>
              <DropdownMenuContent sideOffset={14}>
                {statuses.map((status) => (
                  <DropdownMenuItem
                    key={status.value}
                    defaultValue={status.value}
                    onClick={() => handleBulkUpdate('status', status.value)}
                  >
                    {status.icon && (
                      <status.icon className='size-4 text-muted-foreground' />
                    )}
                    {status.label}
                  </DropdownMenuItem>
                ))}
              </DropdownMenuContent>
            </DropdownMenu>

            <DropdownMenu>
              <Tooltip>
                <TooltipTrigger asChild>
                  <DropdownMenuTrigger asChild>
                    <Button
                      variant='outline'
                      size='icon'
                      className='size-8'
                      disabled={busy}
                      aria-label='Update priority'
                      title='Update priority'
                    >
                      <ArrowUpDown />
                      <span className='sr-only'>Update priority</span>
                    </Button>
                  </DropdownMenuTrigger>
                </TooltipTrigger>
                <TooltipContent>
                  <p>Update priority</p>
                </TooltipContent>
              </Tooltip>
              <DropdownMenuContent sideOffset={14}>
                {priorities.map((priority) => (
                  <DropdownMenuItem
                    key={priority.value}
                    defaultValue={priority.value}
                    onClick={() => handleBulkUpdate('priority', priority.value)}
                  >
                    {priority.icon && (
                      <priority.icon className='size-4 text-muted-foreground' />
                    )}
                    {priority.label}
                  </DropdownMenuItem>
                ))}
              </DropdownMenuContent>
            </DropdownMenu>
          </>
        )}

        <Tooltip>
          <TooltipTrigger asChild>
            <Button
              variant='outline'
              size='icon'
              disabled={busy}
              onClick={handleBulkExport}
              className='size-8'
              aria-label='Export tasks'
              title='Export tasks'
            >
              <Download />
              <span className='sr-only'>Export tasks</span>
            </Button>
          </TooltipTrigger>
          <TooltipContent>
            <p>Export tasks</p>
          </TooltipContent>
        </Tooltip>

        {manage && (
          <Tooltip>
            <TooltipTrigger asChild>
              <Button
                variant='destructive'
                size='icon'
                disabled={busy}
                onClick={() => setShowDeleteConfirm(true)}
                className='size-8'
                aria-label='Delete selected tasks'
                title='Delete selected tasks'
              >
                <Trash2 />
                <span className='sr-only'>Delete selected tasks</span>
              </Button>
            </TooltipTrigger>
            <TooltipContent>
              <p>Delete selected tasks</p>
            </TooltipContent>
          </Tooltip>
        )}
      </BulkActionsToolbar>

      {manage && (
        <TasksMultiDeleteDialog
          open={showDeleteConfirm}
          onOpenChange={setShowDeleteConfirm}
          table={table}
        />
      )}
    </>
  )
}
