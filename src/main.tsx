import { StrictMode } from 'react'
import ReactDOM from 'react-dom/client'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { RouterProvider, createRouter } from '@tanstack/react-router'
import { toast } from 'sonner'
import { useAuthStore } from '@/stores/auth-store'
import { ApiError, onSessionExpired, resetApiSession } from '@/lib/api-client'
import { safeRedirect, sessionChanges } from '@/features/auth/api'
import { DirectionProvider } from './context/direction-provider'
import { FontProvider } from './context/font-provider'
import { ThemeProvider } from './context/theme-provider'
// Generated Routes
import { routeTree } from './routeTree.gen'
// Styles
import './styles/index.css'

const queryClient = new QueryClient({
  defaultOptions: {
    queries: {
      retry: (attempt, error) =>
        attempt < 2 &&
        (!(error instanceof ApiError) ||
          error.status === 0 ||
          error.status >= 500),
      staleTime: 10_000,
    },
  },
})

// Create a new router instance
const router = createRouter({
  routeTree,
  context: { queryClient },
  defaultPreload: 'intent',
  defaultPreloadStaleTime: 0,
})

function endLocalSession(detail: string) {
  const auth = useAuthStore.getState().auth
  if (!auth.user) return
  auth.reset()
  const redirect = safeRedirect(router.history.location.href)
  void queryClient.cancelQueries().then(() => {
    queryClient.clear()
    toast.error(detail)
    void router.navigate({
      to: '/sign-in',
      search: { redirect },
      replace: true,
    })
  })
}

onSessionExpired(() =>
  endLocalSession('Your session ended. Sign in to continue.')
)
sessionChanges?.addEventListener('message', () => {
  resetApiSession()
  endLocalSession('Your session changed in another tab. Sign in to continue.')
})

// Register the router instance for type safety
declare module '@tanstack/react-router' {
  interface Register {
    router: typeof router
  }
}

// Render the app
const rootElement = document.getElementById('root')!
if (!rootElement.innerHTML) {
  const root = ReactDOM.createRoot(rootElement)
  root.render(
    <StrictMode>
      <QueryClientProvider client={queryClient}>
        <ThemeProvider>
          <FontProvider>
            <DirectionProvider>
              <RouterProvider router={router} />
            </DirectionProvider>
          </FontProvider>
        </ThemeProvider>
      </QueryClientProvider>
    </StrictMode>
  )
}
