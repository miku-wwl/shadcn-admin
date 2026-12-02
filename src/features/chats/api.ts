import {
  useInfiniteQuery,
  useMutation,
  useQuery,
  useQueryClient,
} from '@tanstack/react-query'
import { api } from '@/lib/api-client'
import type { Contact, Conversation, Message } from './data/chat-types'

const conversationsKey = ['chats', 'conversations']
const messagesKey = (id: string | null) => ['chats', 'messages', id]

type MessagePage = { messages: Message[]; nextBefore: string | null }

export function useConversations() {
  return useQuery({
    queryKey: conversationsKey,
    queryFn: async ({ signal }) =>
      (await api.get<Conversation[]>('/chats/conversations', { signal })).data,
    refetchInterval: 12_000,
  })
}

export function useContacts(enabled: boolean) {
  return useQuery({
    queryKey: ['chats', 'contacts'],
    queryFn: async ({ signal }) =>
      (await api.get<Contact[]>('/chats/contacts', { signal })).data,
    enabled,
  })
}

export function useMessages(id: string | null) {
  return useInfiniteQuery({
    queryKey: messagesKey(id),
    queryFn: async ({ signal, pageParam }) =>
      (
        await api.get<MessagePage>(`/chats/conversations/${id}/messages`, {
          signal,
          params: { before: pageParam || undefined },
        })
      ).data,
    initialPageParam: '',
    getNextPageParam: (last) => last.nextBefore ?? undefined,
    enabled: !!id,
    refetchInterval: id ? 6_000 : false,
  })
}

export function useStartConversation() {
  const client = useQueryClient()
  return useMutation({
    mutationFn: async (memberIds: string[]) =>
      (await api.post<Conversation>('/chats/conversations', { memberIds }))
        .data,
    onSuccess: (conversation) => {
      client.setQueryData<Conversation[]>(conversationsKey, (existing = []) => [
        conversation,
        ...existing.filter(({ id }) => id !== conversation.id),
      ])
      void client.invalidateQueries({ queryKey: conversationsKey })
    },
  })
}

export function useSendMessage() {
  const client = useQueryClient()
  return useMutation({
    mutationFn: async ({ id, content }: { id: string; content: string }) =>
      (
        await api.post<Message>(`/chats/conversations/${id}/messages`, {
          content,
        })
      ).data,
    onSuccess: async (_message, { id }) => {
      await Promise.all([
        client.invalidateQueries({ queryKey: messagesKey(id) }),
        client.invalidateQueries({ queryKey: conversationsKey }),
      ])
    },
  })
}
