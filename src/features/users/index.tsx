import { getRouteApi } from '@tanstack/react-router'
import { useAuthStore } from '@/stores/auth-store'
import { ConfigDrawer } from '@/components/config-drawer'
import { Header } from '@/components/layout/header'
import { Main } from '@/components/layout/main'
import { ProfileDropdown } from '@/components/profile-dropdown'
import { RequestState } from '@/components/request-state'
import { Search } from '@/components/search'
import { ThemeSwitch } from '@/components/theme-switch'
import { canAdminister } from '@/features/auth/permissions'
import { useUsersQuery } from './api'
import { UsersDialogs } from './components/users-dialogs'
import { UsersPrimaryButtons } from './components/users-primary-buttons'
import { UsersProvider } from './components/users-provider'
import { UsersTable } from './components/users-table'

const route = getRouteApi('/_authenticated/users/')

export function Users() {
  const search = route.useSearch()
  const navigate = route.useNavigate()
  const users = useUsersQuery()
  const manage = canAdminister(useAuthStore((state) => state.auth.user?.role))

  return (
    <UsersProvider>
      <Header fixed>
        <Search className='me-auto' />
        <ThemeSwitch />
        <ConfigDrawer />
        <ProfileDropdown />
      </Header>

      <Main className='flex flex-1 flex-col gap-4 sm:gap-6'>
        <div className='flex flex-wrap items-end justify-between gap-2'>
          <div>
            <h2 className='text-2xl font-bold tracking-tight'>User List</h2>
            <p className='text-muted-foreground'>
              Manage your users and their roles here.
            </p>
          </div>
          {manage && <UsersPrimaryButtons />}
        </div>
        <RequestState
          pending={users.isPending}
          error={users.error}
          retry={() => void users.refetch()}
        />
        {users.data && (
          <UsersTable data={users.data} search={search} navigate={navigate} />
        )}
      </Main>

      {manage && <UsersDialogs />}
    </UsersProvider>
  )
}
