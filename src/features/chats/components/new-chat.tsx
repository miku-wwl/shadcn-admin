import { useState } from 'react'
import { Check, X } from 'lucide-react'
import { toast } from 'sonner'
import { errorMessage } from '@/lib/api-client'
import { Avatar, AvatarFallback } from '@/components/ui/avatar'
import { Badge } from '@/components/ui/badge'
import { Button } from '@/components/ui/button'
import {
  Command,
  CommandEmpty,
  CommandGroup,
  CommandInput,
  CommandItem,
  CommandList,
} from '@/components/ui/command'
import {
  Dialog,
  DialogContent,
  DialogDescription,
  DialogHeader,
  DialogTitle,
} from '@/components/ui/dialog'
import { RequestState } from '@/components/request-state'
import { useContacts, useStartConversation } from '../api'
import type { Contact } from '../data/chat-types'

type NewChatProps = {
  onStart: (id: string) => void
  open: boolean
  onOpenChange: (open: boolean) => void
}
export function NewChat({ onStart, onOpenChange, open }: NewChatProps) {
  const [selectedUsers, setSelectedUsers] = useState<Contact[]>([])
  const contacts = useContacts(open)
  const start = useStartConversation()

  const handleSelectUser = (user: Contact) => {
    if (!selectedUsers.find((u) => u.id === user.id)) {
      if (selectedUsers.length < 20) setSelectedUsers([...selectedUsers, user])
    } else {
      handleRemoveUser(user.id)
    }
  }

  const handleRemoveUser = (userId: string) => {
    setSelectedUsers(selectedUsers.filter((user) => user.id !== userId))
  }

  const handleOpenChange = (newOpen: boolean) => {
    if (start.isPending) return
    onOpenChange(newOpen)
    // Reset selected users when dialog closes
    if (!newOpen) {
      setSelectedUsers([])
    }
  }

  async function openChat() {
    try {
      const conversation = await start.mutateAsync(
        selectedUsers.map(({ id }) => id)
      )
      onStart(conversation.id)
      setSelectedUsers([])
      onOpenChange(false)
    } catch (error) {
      toast.error(errorMessage(error))
    }
  }

  return (
    <Dialog open={open} onOpenChange={handleOpenChange}>
      <DialogContent className='sm:max-w-150'>
        <DialogHeader>
          <DialogTitle>New message</DialogTitle>
          <DialogDescription>
            Select up to 20 people for the conversation.
          </DialogDescription>
        </DialogHeader>
        <div className='flex flex-col gap-4'>
          <div className='flex flex-wrap items-baseline-last gap-2'>
            <span className='min-h-6 text-sm text-muted-foreground'>To:</span>
            {selectedUsers.map((user) => (
              <Badge key={user.id} variant='default'>
                {user.name}
                <button
                  className='ms-1 rounded-full ring-offset-background outline-hidden focus:ring-2 focus:ring-ring focus:ring-offset-2'
                  onKeyDown={(e) => {
                    if (e.key === 'Enter') {
                      handleRemoveUser(user.id)
                    }
                  }}
                  onClick={() => handleRemoveUser(user.id)}
                >
                  <X className='h-3 w-3 text-muted-foreground hover:text-foreground' />
                </button>
              </Badge>
            ))}
          </div>
          <RequestState
            pending={contacts.isPending}
            error={contacts.error}
            retry={() => void contacts.refetch()}
          />
          <Command className='rounded-lg border'>
            <CommandInput
              placeholder='Search people...'
              className='text-foreground'
            />
            <CommandList>
              <CommandEmpty>No people found.</CommandEmpty>
              <CommandGroup>
                {contacts.data?.map((user) => (
                  <CommandItem
                    key={user.id}
                    value={`${user.name} ${user.username}`}
                    onSelect={() => handleSelectUser(user)}
                    className='flex items-center justify-between gap-2 hover:bg-accent hover:text-accent-foreground'
                  >
                    <div className='flex items-center gap-2'>
                      <Avatar className='h-8 w-8'>
                        <AvatarFallback>
                          {user.name
                            .split(' ')
                            .slice(0, 2)
                            .map((part) => part[0])
                            .join('')}
                        </AvatarFallback>
                      </Avatar>
                      <div className='flex flex-col'>
                        <span className='text-sm font-medium'>{user.name}</span>
                        <span className='text-xs text-accent-foreground/70'>
                          {user.username}
                        </span>
                      </div>
                    </div>

                    {selectedUsers.find((u) => u.id === user.id) && (
                      <Check className='h-4 w-4' />
                    )}
                  </CommandItem>
                ))}
              </CommandGroup>
            </CommandList>
          </Command>
          <Button
            variant={'default'}
            onClick={() => void openChat()}
            disabled={selectedUsers.length === 0 || start.isPending}
          >
            {start.isPending ? 'Opening…' : 'Chat'}
          </Button>
        </div>
      </DialogContent>
    </Dialog>
  )
}
