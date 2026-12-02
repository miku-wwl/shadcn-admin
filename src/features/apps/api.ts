import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { api } from '@/lib/api-client'

type Integration = {
  id: string
  name: string
  description: string
  enabled: boolean
  connectionStatus: 'not_configured'
}

export function useIntegrations() {
  return useQuery({
    queryKey: ['integrations'],
    queryFn: async ({ signal }) =>
      (await api.get<Integration[]>('/integrations', { signal })).data,
  })
}

export function useIntegrationUpdate() {
  const client = useQueryClient()
  return useMutation({
    mutationFn: async ({ id, enabled }: { id: string; enabled: boolean }) =>
      (await api.patch<Integration>(`/integrations/${id}`, { enabled })).data,
    onSuccess: () => client.invalidateQueries({ queryKey: ['integrations'] }),
  })
}
