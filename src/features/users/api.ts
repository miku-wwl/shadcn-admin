import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import type { Role } from '@/stores/auth-store'
import { api } from '@/lib/api-client'
import { userSchema, type UserStatus } from './data/schema'

type UserFields = {
  firstName: string
  lastName: string
  username: string
  email: string
  phoneNumber: string
  role: string
  password?: string
  status?: UserStatus
}

export const usersApi = {
  async create(fields: UserFields) {
    await api.post('/users', fields)
  },
  async update(id: string, fields: UserFields) {
    await api.patch(`/users/${id}`, fields)
  },
  async remove({ id, confirmation }: { id: string; confirmation: string }) {
    await api.delete(`/users/${id}`, { data: { confirmation } })
  },
  async invite(fields: { email: string; role: string; message?: string }) {
    await api.post('/users/invitations', fields)
  },
  async bulkStatus(fields: { ids: string[]; status: UserStatus }) {
    await api.post('/users/bulk-status', fields)
  },
  async bulkInvite(ids: string[]) {
    await api.post('/users/bulk-invite', { ids })
  },
  async bulkDelete(fields: { ids: string[]; confirmation: string }) {
    await api.post('/users/bulk-delete', fields)
  },
}

export function useUsersQuery() {
  return useQuery({
    queryKey: ['users'],
    queryFn: async ({ signal }) =>
      userSchema.array().parse((await api.get('/users', { signal })).data),
  })
}

export function useUserMutation<T>(mutationFn: (value: T) => Promise<void>) {
  const client = useQueryClient()
  return useMutation({
    mutationFn,
    gcTime: 0,
    onSuccess: async () => {
      await Promise.all([
        client.invalidateQueries({ queryKey: ['users'] }),
        client.invalidateQueries({ queryKey: ['chats'] }),
        client.invalidateQueries({ queryKey: ['auth/me'] }),
      ])
    },
  })
}

export function roleOptions<T extends { value: Role }>(
  role: Role | undefined,
  roles: readonly T[]
) {
  return roles.filter(
    (option) =>
      role === 'superadmin' ||
      (role === 'admin' &&
        (option.value === 'manager' || option.value === 'cashier'))
  )
}
