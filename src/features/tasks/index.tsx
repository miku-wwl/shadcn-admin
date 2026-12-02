import { useAuthStore } from '@/stores/auth-store'
import { ConfigDrawer } from '@/components/config-drawer'
import { Header } from '@/components/layout/header'
import { Main } from '@/components/layout/main'
import { ProfileDropdown } from '@/components/profile-dropdown'
import { RequestState } from '@/components/request-state'
import { Search } from '@/components/search'
import { ThemeSwitch } from '@/components/theme-switch'
import { canManageTasks } from '@/features/auth/permissions'
import { useTasksQuery } from './api'
import { TasksDialogs } from './components/tasks-dialogs'
import { TasksPrimaryButtons } from './components/tasks-primary-buttons'
import { TasksProvider } from './components/tasks-provider'
import { TasksTable } from './components/tasks-table'

export function Tasks() {
  const tasks = useTasksQuery()
  const manage = canManageTasks(useAuthStore((state) => state.auth.user?.role))
  return (
    <TasksProvider>
      <Header fixed>
        <Search className='me-auto' />
        <ThemeSwitch />
        <ConfigDrawer />
        <ProfileDropdown />
      </Header>

      <Main className='flex flex-1 flex-col gap-4 sm:gap-6'>
        <div className='flex flex-wrap items-end justify-between gap-2'>
          <div>
            <h2 className='text-2xl font-bold tracking-tight'>Tasks</h2>
            <p className='text-muted-foreground'>View and track tasks.</p>
          </div>
          {manage && <TasksPrimaryButtons />}
        </div>
        <RequestState
          pending={tasks.isPending}
          error={tasks.error}
          retry={() => void tasks.refetch()}
        />
        {tasks.data && <TasksTable data={tasks.data} />}
      </Main>

      {manage && <TasksDialogs />}
    </TasksProvider>
  )
}
