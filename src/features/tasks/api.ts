import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { api, downloadCsv } from '@/lib/api-client'
import { type Task, taskSchema } from './data/schema'

type TaskFields = Pick<Task, 'title' | 'status' | 'label' | 'priority'>

export const tasksApi = {
  async create(fields: TaskFields) {
    await api.post('/tasks', fields)
  },
  async update(id: string, fields: Partial<TaskFields>) {
    await api.patch(`/tasks/${id}`, fields)
  },
  async remove(id: string) {
    await api.delete(`/tasks/${id}`)
  },
  async bulkUpdate(fields: Partial<TaskFields> & { ids: string[] }) {
    await api.post('/tasks/bulk-update', fields)
  },
  async bulkDelete(ids: string[]) {
    await api.post('/tasks/bulk-delete', { ids })
  },
  async import(file: File) {
    const payload = new FormData()
    payload.set('file', file)
    return (await api.post<{ imported: number }>('/tasks/import', payload)).data
  },
  export(ids: string[]) {
    return downloadCsv('/tasks/export', 'tasks.csv', { ids: ids.join(',') })
  },
}

export function useTasksQuery() {
  return useQuery({
    queryKey: ['tasks'],
    queryFn: async ({ signal }) =>
      taskSchema.array().parse((await api.get('/tasks', { signal })).data),
  })
}

export function useTaskMutation<T, TResult>(
  mutationFn: (value: T) => Promise<TResult>
) {
  const client = useQueryClient()
  return useMutation({
    mutationFn,
    onSuccess: () => client.invalidateQueries({ queryKey: ['tasks'] }),
  })
}
