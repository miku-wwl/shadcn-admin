import { useEffect, useRef } from 'react'
import { useFont } from '@/context/font-provider'
import { useTheme } from '@/context/theme-provider'
import { useSettings } from '../api'

export function AppearanceSync() {
  const { data } = useSettings('appearance')
  const { setFont } = useFont()
  const { setTheme } = useTheme()
  const applied = useRef<typeof data>(undefined)

  useEffect(() => {
    if (data?.theme && data !== applied.current) {
      applied.current = data
      setTheme(data.theme)
      setFont(data.font)
    }
  }, [data, setFont, setTheme])

  return null
}
