import { create } from 'zustand'

export type Role = 'superadmin' | 'admin' | 'manager' | 'cashier'

export interface AuthUser {
  id: string
  firstName: string
  lastName: string
  username: string
  email: string
  role: Role
}

interface AuthState {
  auth: {
    user: AuthUser | null
    setUser: (user: AuthUser | null) => void
    reset: () => void
  }
}

export const useAuthStore = create<AuthState>()((set) => ({
  auth: {
    user: null,
    setUser: (user) => set((state) => ({ auth: { ...state.auth, user } })),
    reset: () => set((state) => ({ auth: { ...state.auth, user: null } })),
  },
}))
