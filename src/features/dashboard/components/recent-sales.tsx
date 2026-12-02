import { Avatar, AvatarFallback } from '@/components/ui/avatar'
import type { Sale } from '../api'

const usd = new Intl.NumberFormat('en-US', {
  style: 'currency',
  currency: 'USD',
})

export function RecentSales({ sales }: { sales: Sale[] }) {
  if (!sales.length)
    return (
      <p className='text-sm text-muted-foreground'>No sales in this period.</p>
    )
  return (
    <div className='space-y-8'>
      {sales.map((sale) => (
        <div key={sale.id} className='flex items-center gap-4'>
          <Avatar className='h-9 w-9'>
            <AvatarFallback>
              {sale.customerName
                .split(/\s+/)
                .slice(0, 2)
                .map((part) => part[0])
                .join('')}
            </AvatarFallback>
          </Avatar>
          <div className='flex flex-1 flex-wrap items-center justify-between gap-2'>
            <div className='space-y-1'>
              <p className='text-sm leading-none font-medium'>
                {sale.customerName}
              </p>
              <p className='text-sm text-muted-foreground'>
                {sale.customerEmail}
              </p>
            </div>
            <div className='font-medium'>{usd.format(sale.amount)}</div>
          </div>
        </div>
      ))}
    </div>
  )
}
