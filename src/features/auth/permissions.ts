import type { Role } from '@/stores/auth-store'

export const canReadUsers = (role?: Role) =>
  role === 'superadmin' || role === 'admin' || role === 'manager'

export const canAdminister = (role?: Role) =>
  role === 'superadmin' || role === 'admin'

export const canManageTasks = (role?: Role) =>
  canAdminister(role) || role === 'manager'

export const canManageUser = (actor: Role | undefined, target: Role) =>
  actor === 'superadmin' ||
  (actor === 'admin' && (target === 'manager' || target === 'cashier'))
