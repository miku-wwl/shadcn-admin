import { useState } from 'react'
import { Fragment } from 'react/jsx-runtime'
import { format } from 'date-fns'
import {
  ArrowLeft,
  MoreVertical,
  Edit,
  Paperclip,
  Phone,
  ImagePlus,
  Plus,
  Search as SearchIcon,
  Send,
  Video,
  MessagesSquare,
} from 'lucide-react'
import { toast } from 'sonner'
import { useAuthStore } from '@/stores/auth-store'
import { errorMessage } from '@/lib/api-client'
import { cn, getDisplayNameInitials } from '@/lib/utils'
import { Avatar, AvatarFallback } from '@/components/ui/avatar'
import { Button } from '@/components/ui/button'
import { ScrollArea } from '@/components/ui/scroll-area'
import { Separator } from '@/components/ui/separator'
import { ConfigDrawer } from '@/components/config-drawer'
import { Header } from '@/components/layout/header'
import { Main } from '@/components/layout/main'
import { ProfileDropdown } from '@/components/profile-dropdown'
import { RequestState } from '@/components/request-state'
import { Search } from '@/components/search'
import { ThemeSwitch } from '@/components/theme-switch'
import { useConversations, useMessages, useSendMessage } from './api'
import { NewChat } from './components/new-chat'
import type { Message } from './data/chat-types'

export function Chats() {
  const [search, setSearch] = useState('')
  const [selectedId, setSelectedId] = useState<string | null>(null)
  const [mobileOpen, setMobileOpen] = useState(false)
  const [draft, setDraft] = useState('')
  const [createConversationDialogOpened, setCreateConversationDialog] =
    useState(false)
  const me = useAuthStore((state) => state.auth.user?.id)
  const conversations = useConversations()
  const selected = conversations.data?.find(({ id }) => id === selectedId)
  const messages = useMessages(selected?.id ?? null)
  const send = useSendMessage()
  const filteredChatList =
    conversations.data?.filter(({ title, subtitle }) =>
      `${title} ${subtitle}`.toLowerCase().includes(search.trim().toLowerCase())
    ) ?? []
  const groups = new Map<string, Message[]>()
  for (const page of messages.data?.pages ?? []) {
    for (const message of [...page.messages].reverse()) {
      const day = format(new Date(message.createdAt), 'd MMM, yyyy')
      const group = groups.get(day) ?? []
      group.push(message)
      groups.set(day, group)
    }
  }

  function select(id: string) {
    if (id !== selectedId) setDraft('')
    setSelectedId(id)
    setMobileOpen(true)
  }

  async function submit() {
    const content = draft.trim()
    if (!selectedId || !content || send.isPending) return
    try {
      await send.mutateAsync({ id: selectedId, content })
      setDraft((current) => (current.trim() === content ? '' : current))
    } catch (error) {
      toast.error(errorMessage(error))
    }
  }

  return (
    <>
      {/* ===== Top Heading ===== */}
      <Header>
        <Search className='me-auto' />
        <ThemeSwitch />
        <ConfigDrawer />
        <ProfileDropdown />
      </Header>

      <Main fixed>
        <section className='flex h-full gap-6'>
          {/* Left Side */}
          <div className='flex w-full flex-col gap-2 sm:w-56 lg:w-72 2xl:w-80'>
            <div className='sticky top-0 z-10 -mx-4 bg-background px-4 pb-3 shadow-md sm:static sm:z-auto sm:mx-0 sm:p-0 sm:shadow-none'>
              <div className='flex items-center justify-between py-2'>
                <div className='flex gap-2'>
                  <h1 className='text-2xl font-bold'>Inbox</h1>
                  <MessagesSquare size={20} />
                </div>

                <Button
                  size='icon'
                  variant='ghost'
                  aria-label='New conversation'
                  onClick={() => setCreateConversationDialog(true)}
                  className='rounded-lg'
                >
                  <Edit size={24} className='stroke-muted-foreground' />
                </Button>
              </div>

              <label
                className={cn(
                  'focus-within:ring-1 focus-within:ring-ring focus-within:outline-hidden',
                  'flex h-10 w-full items-center space-x-0 rounded-md border border-border ps-2'
                )}
              >
                <SearchIcon size={15} className='me-2 stroke-slate-500' />
                <span className='sr-only'>Search</span>
                <input
                  type='text'
                  className='w-full flex-1 bg-inherit text-sm focus-visible:outline-hidden'
                  placeholder='Search chat...'
                  value={search}
                  onChange={(e) => setSearch(e.target.value)}
                />
              </label>
            </div>

            <ScrollArea className='-mx-3 h-full overflow-scroll p-3'>
              <RequestState
                pending={conversations.isPending}
                error={conversations.error}
                retry={() => void conversations.refetch()}
              />
              {conversations.data && !filteredChatList.length && (
                <p className='p-2 text-sm text-muted-foreground'>
                  No conversations found.
                </p>
              )}
              {filteredChatList.map(({ id, title, lastMessage }) => {
                const lastMsg = lastMessage
                  ? `${lastMessage.senderId === me ? 'You: ' : ''}${lastMessage.content}`
                  : 'No messages yet'
                return (
                  <Fragment key={id}>
                    <button
                      type='button'
                      className={cn(
                        'group hover:bg-accent hover:text-accent-foreground',
                        `flex w-full rounded-md px-2 py-2 text-start text-sm`,
                        selectedId === id && 'sm:bg-muted'
                      )}
                      onClick={() => select(id)}
                    >
                      <div className='flex gap-2'>
                        <Avatar>
                          <AvatarFallback>
                            {getDisplayNameInitials(title)}
                          </AvatarFallback>
                        </Avatar>
                        <div>
                          <span className='col-start-2 row-span-2 font-medium'>
                            {title}
                          </span>
                          <span className='col-start-2 row-span-2 row-start-2 line-clamp-2 text-ellipsis text-muted-foreground group-hover:text-accent-foreground/90'>
                            {lastMsg}
                          </span>
                        </div>
                      </div>
                    </button>
                    <Separator className='my-1' />
                  </Fragment>
                )
              })}
            </ScrollArea>
          </div>

          {/* Right Side */}
          {selected ? (
            <div
              className={cn(
                'absolute inset-0 start-full z-50 hidden w-full flex-1 flex-col border bg-background shadow-xs sm:static sm:z-auto sm:flex sm:rounded-md',
                mobileOpen && 'inset-s-0 flex'
              )}
            >
              {/* Top Part */}
              <div className='mb-1 flex flex-none justify-between bg-card p-4 shadow-lg sm:rounded-t-md'>
                {/* Left */}
                <div className='flex gap-3'>
                  <Button
                    size='icon'
                    variant='ghost'
                    className='-ms-2 h-full sm:hidden'
                    aria-label='Back to inbox'
                    onClick={() => setMobileOpen(false)}
                  >
                    <ArrowLeft className='rtl:rotate-180' />
                  </Button>
                  <div className='flex items-center gap-2 lg:gap-4'>
                    <Avatar className='size-9 lg:size-11'>
                      <AvatarFallback>
                        {getDisplayNameInitials(selected.title)}
                      </AvatarFallback>
                    </Avatar>
                    <div>
                      <span className='col-start-2 row-span-2 text-sm font-medium lg:text-base'>
                        {selected.title}
                      </span>
                      <span className='col-start-2 row-span-2 row-start-2 line-clamp-1 block max-w-32 text-xs text-nowrap text-ellipsis text-muted-foreground lg:max-w-none lg:text-sm'>
                        {selected.subtitle}
                      </span>
                    </div>
                  </div>
                </div>

                {/* Right */}
                <div className='-me-1 flex items-center gap-1 lg:gap-2'>
                  <Button
                    size='icon'
                    variant='ghost'
                    className='hidden size-8 rounded-full sm:inline-flex lg:size-10'
                    disabled
                    title='Calls unavailable'
                  >
                    <Video size={22} className='stroke-muted-foreground' />
                  </Button>
                  <Button
                    size='icon'
                    variant='ghost'
                    className='hidden size-8 rounded-full sm:inline-flex lg:size-10'
                    disabled
                    title='Calls unavailable'
                  >
                    <Phone size={22} className='stroke-muted-foreground' />
                  </Button>
                  <Button
                    size='icon'
                    variant='ghost'
                    className='h-10 rounded-md sm:h-8 sm:w-4 lg:h-10 lg:w-6'
                    disabled
                  >
                    <MoreVertical className='stroke-muted-foreground sm:size-5' />
                  </Button>
                </div>
              </div>

              {/* Conversation */}
              <div className='flex flex-1 flex-col gap-2 rounded-md px-4 pt-0 pb-4'>
                <div className='flex size-full flex-1'>
                  <div className='chat-text-container relative -me-4 flex flex-1 flex-col overflow-y-hidden'>
                    <div className='chat-flex flex h-40 w-full grow flex-col-reverse justify-start gap-4 overflow-y-auto py-2 pe-4 pb-4'>
                      <RequestState
                        pending={messages.isPending}
                        error={messages.error}
                        retry={() => void messages.refetch()}
                      />
                      {messages.data && !groups.size && (
                        <p className='text-center text-sm text-muted-foreground'>
                          Start the conversation with a message.
                        </p>
                      )}
                      {[...groups].map(([key, group]) => (
                        <Fragment key={key}>
                          {group.map((msg) => (
                            <div
                              key={msg.id}
                              className={cn(
                                'chat-box max-w-72 px-3 py-2 wrap-break-word shadow-lg',
                                msg.senderId === me
                                  ? 'self-end rounded-[16px_16px_0_16px] bg-primary/90 text-primary-foreground/75'
                                  : 'self-start rounded-[16px_16px_16px_0] bg-muted'
                              )}
                            >
                              {msg.senderId !== me && (
                                <span className='block text-xs font-medium'>
                                  {msg.senderName}
                                </span>
                              )}
                              {msg.content}{' '}
                              <span
                                className={cn(
                                  'mt-1 block text-xs font-light text-foreground/75 italic',
                                  msg.senderId === me &&
                                    'text-end text-primary-foreground/85'
                                )}
                              >
                                {format(new Date(msg.createdAt), 'h:mm a')}
                              </span>
                            </div>
                          ))}
                          <div className='text-center text-xs'>{key}</div>
                        </Fragment>
                      ))}
                      {messages.hasNextPage && (
                        <Button
                          size='sm'
                          variant='ghost'
                          disabled={messages.isFetching}
                          onClick={() => void messages.fetchNextPage()}
                        >
                          Load older messages
                        </Button>
                      )}
                    </div>
                  </div>
                </div>
                <form
                  className='flex w-full flex-none gap-2'
                  onSubmit={(event) => {
                    event.preventDefault()
                    void submit()
                  }}
                >
                  <div className='flex flex-1 items-center gap-2 rounded-md border border-input bg-card px-2 py-1 focus-within:ring-1 focus-within:ring-ring focus-within:outline-hidden lg:gap-4'>
                    <div className='space-x-1'>
                      <Button
                        size='icon'
                        type='button'
                        variant='ghost'
                        disabled
                        title='Attachments unavailable'
                        className='h-8 rounded-md'
                      >
                        <Plus size={20} className='stroke-muted-foreground' />
                      </Button>
                      <Button
                        size='icon'
                        type='button'
                        variant='ghost'
                        disabled
                        title='Attachments unavailable'
                        className='hidden h-8 rounded-md lg:inline-flex'
                      >
                        <ImagePlus
                          size={20}
                          className='stroke-muted-foreground'
                        />
                      </Button>
                      <Button
                        size='icon'
                        type='button'
                        variant='ghost'
                        disabled
                        title='Attachments unavailable'
                        className='hidden h-8 rounded-md lg:inline-flex'
                      >
                        <Paperclip
                          size={20}
                          className='stroke-muted-foreground'
                        />
                      </Button>
                    </div>
                    <label className='flex-1'>
                      <span className='sr-only'>Chat Text Box</span>
                      <input
                        type='text'
                        placeholder='Type your messages...'
                        maxLength={4000}
                        value={draft}
                        onChange={(event) => setDraft(event.target.value)}
                        className='h-8 w-full bg-inherit focus-visible:outline-hidden'
                      />
                    </label>
                    <Button
                      variant='ghost'
                      size='icon'
                      type='submit'
                      aria-label='Send message'
                      disabled={!draft.trim() || send.isPending}
                      className='hidden sm:inline-flex'
                    >
                      <Send size={20} />
                    </Button>
                  </div>
                  <Button
                    type='submit'
                    disabled={!draft.trim() || send.isPending}
                    className='h-full sm:hidden'
                  >
                    <Send size={18} /> Send
                  </Button>
                </form>
              </div>
            </div>
          ) : (
            <div
              className={cn(
                'absolute inset-0 start-full z-50 hidden w-full flex-1 flex-col justify-center rounded-md border bg-card shadow-xs sm:static sm:z-auto sm:flex'
              )}
            >
              <div className='flex flex-col items-center space-y-6'>
                <div className='flex size-16 items-center justify-center rounded-full border-2 border-border'>
                  <MessagesSquare className='size-8' />
                </div>
                <div className='space-y-2 text-center'>
                  <h1 className='text-xl font-semibold'>Your messages</h1>
                  <p className='text-sm text-muted-foreground'>
                    Send a message to start a chat.
                  </p>
                </div>
                <Button onClick={() => setCreateConversationDialog(true)}>
                  Send message
                </Button>
              </div>
            </div>
          )}
        </section>
        <NewChat
          onStart={select}
          onOpenChange={setCreateConversationDialog}
          open={createConversationDialogOpened}
        />
      </Main>
    </>
  )
}
