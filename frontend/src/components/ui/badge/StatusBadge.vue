<script lang="ts">
export type DomainStatus =
  // Booking statuses
  | 'HELD'
  | 'PENDING'
  | 'CONFIRMED'
  | 'CANCELLED'
  | 'EXPIRED'
  | 'COMPLETED'
  // Payment & Escrow statuses
  | 'PAYMENT_PENDING'
  | 'PAYMENT_SUCCESS'
  | 'PAYMENT_FAILED'
  | 'SUCCESS'
  | 'FAILED'
  | 'REFUNDED'
  | 'SETTLED'
  | 'UNSETTLED'
  // Partner / Approval / IAM statuses
  | 'APPROVED'
  | 'PENDING_APPROVAL'
  | 'REJECTED'
  | 'SUSPENDED'
  | 'LOCKED'
  // Trip / Schedule statuses
  | 'SCHEDULED'
  | 'ACTIVE'
  | 'DELAYED'
  | 'IN_TRANSIT'
  | 'ARRIVED'
  // Bus / Maintenance statuses
  | 'MAINTENANCE'
  | 'INACTIVE'
</script>

<script setup lang="ts">
import { computed } from 'vue'
import { cn } from '@/lib/utils'

const props = defineProps<{
  status: DomainStatus | string
  label?: string
  class?: any
}>()

const statusConfig = computed(() => {
  const s = String(props.status || '').toUpperCase()
  const displayLabel = props.label || s.replace(/_/g, ' ')

  switch (s) {
    case 'CONFIRMED':
    case 'PAYMENT_SUCCESS':
    case 'SUCCESS':
    case 'APPROVED':
    case 'SETTLED':
    case 'COMPLETED':
    case 'ARRIVED':
    case 'ACTIVE':
      return {
        label: displayLabel,
        variant: 'default' as const,
        classes: 'bg-emerald-50 text-emerald-800 border-transparent dark:bg-emerald-500/10 dark:text-emerald-300'
      }
    case 'HELD':
    case 'PENDING':
    case 'PENDING_APPROVAL':
    case 'PAYMENT_PENDING':
    case 'UNSETTLED':
      return {
        label: displayLabel,
        variant: 'outline' as const,
        classes: 'bg-amber-50 text-amber-800 border-transparent dark:bg-amber-500/10 dark:text-amber-300'
      }
    case 'CANCELLED':
    case 'REJECTED':
    case 'SUSPENDED':
    case 'LOCKED':
    case 'PAYMENT_FAILED':
    case 'FAILED':
    case 'INACTIVE':
      return {
        label: displayLabel,
        variant: 'destructive' as const,
        classes: 'bg-red-50 text-red-800 border-transparent dark:bg-red-500/10 dark:text-red-300'
      }
    case 'DELAYED':
    case 'MAINTENANCE':
      return {
        label: displayLabel,
        variant: 'secondary' as const,
        classes: 'bg-orange-50 text-orange-800 border-transparent dark:bg-orange-500/10 dark:text-orange-300'
      }
    case 'SCHEDULED':
    case 'IN_TRANSIT':
      return {
        label: displayLabel,
        variant: 'secondary' as const,
        classes: 'bg-sky-50 text-sky-800 border-transparent dark:bg-sky-500/10 dark:text-sky-300'
      }
    case 'REFUNDED':
      return {
        label: displayLabel,
        variant: 'secondary' as const,
        classes: 'bg-violet-50 text-violet-800 border-transparent dark:bg-violet-500/10 dark:text-violet-300'
      }
    case 'EXPIRED':
    default:
      return {
        label: displayLabel,
        variant: 'secondary' as const,
        classes: 'bg-muted text-muted-foreground border-transparent'
      }
  }
})
</script>

<template>
  <span
    :class="
      cn(
        'inline-flex items-center whitespace-nowrap rounded-full border px-2.5 py-1 text-xs font-semibold leading-none transition-colors focus:outline-none focus:ring-2 focus:ring-ring focus:ring-offset-2',
        statusConfig.classes,
        props.class
      )
    "
  >
    <span class="mr-1.5 h-1.5 w-1.5 rounded-full bg-current" />
    {{ statusConfig.label }}
  </span>
</template>
