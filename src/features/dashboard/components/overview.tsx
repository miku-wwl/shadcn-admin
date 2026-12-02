import { Bar, BarChart, ResponsiveContainer, XAxis, YAxis } from 'recharts'
import type { RevenuePoint } from '../api'

export function Overview({ data }: { data: RevenuePoint[] }) {
  return (
    <ResponsiveContainer width='100%' height={350}>
      <BarChart data={data}>
        <XAxis
          dataKey='name'
          tickFormatter={(month: string) =>
            new Intl.DateTimeFormat('en', {
              month: 'short',
              timeZone: 'UTC',
            }).format(new Date(month + '-01T00:00:00Z'))
          }
          stroke='#888888'
          fontSize={12}
          tickLine={false}
          axisLine={false}
        />
        <YAxis
          direction='ltr'
          stroke='#888888'
          fontSize={12}
          tickLine={false}
          axisLine={false}
          tickFormatter={(value) => `$${value}`}
        />
        <Bar
          dataKey='total'
          fill='currentColor'
          radius={[4, 4, 0, 0]}
          className='fill-primary'
        />
      </BarChart>
    </ResponsiveContainer>
  )
}
