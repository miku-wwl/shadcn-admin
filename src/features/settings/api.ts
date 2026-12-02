import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import type { fonts } from '@/config/fonts'
import { useAuthStore, type AuthUser } from '@/stores/auth-store'
import { api } from '@/lib/api-client'

type Appearance = { theme: 'light' | 'dark'; font: (typeof fonts)[number] }

export type AccountSettings = {
  name: string
  dob: string | null
  language: 'en' | 'fr' | 'de' | 'es' | 'pt' | 'ru' | 'ja' | 'ko' | 'zh'
}

export type Settings = {
  profile: {
    username: string
    email: string | null
    bio: string
    urls: { value: string }[]
    verifiedEmails: string[]
  }
  account: AccountSettings
  appearance: Appearance | { theme: null; font: null }
  notifications: {
    type: 'all' | 'mentions' | 'none'
    mobile?: boolean
    communication_emails?: boolean
    social_emails?: boolean
    marketing_emails?: boolean
    security_emails: boolean
  }
  display: { items: string[] }
}

type SettingsInput = Omit<Settings, 'appearance' | 'profile'> & {
  profile: Omit<Settings['profile'], 'verifiedEmails' | 'urls'> & {
    urls?: Settings['profile']['urls']
  }
  appearance: Appearance
}

export function useSettings<K extends keyof Settings>(
  section: K,
  enabled = true
) {
  return useQuery({
    queryKey: ['settings', section],
    queryFn: async ({ signal }) =>
      (await api.get<Settings[K]>(`/settings/${section}`, { signal })).data,
    enabled,
  })
}

export function useAccountSettings(enabled: boolean) {
  return useSettings('account', enabled)
}

export function useSaveSettings<K extends keyof Settings>(section: K) {
  const client = useQueryClient()
  return useMutation({
    mutationFn: async (input: SettingsInput[K]) =>
      (await api.put<Settings[K]>(`/settings/${section}`, input)).data,
    onSuccess: (saved, input) => {
      client.setQueryData(['settings', section], saved)
      if ('username' in input) {
        const { auth } = useAuthStore.getState()
        if (auth.user) {
          const user: AuthUser = {
            ...auth.user,
            username: input.username.trim(),
          }
          auth.setUser(user)
          client.setQueryData(['auth/me'], user)
          void client.invalidateQueries({ queryKey: ['users'] })
        }
      }
    },
  })
}
