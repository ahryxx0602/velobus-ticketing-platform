<script lang="ts">
export type DomainStatus =
  // Booking statuses
  | 'PENDING'
  | 'CONFIRMED'
  | 'CANCELLED'
  | 'EXPIRED'
  | 'COMPLETED'
  // Payment statuses
  | 'PAYMENT_PENDING'
  | 'PAYMENT_SUCCESS'
  | 'PAYMENT_FAILED'
  | 'REFUNDED'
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
  const s = props.status.toUpperCase()
  switch (s) {
    case 'CONFIRMED':
    case 'PAYMENT_SUCCESS':
    case 'COMPLETED':
    case 'ARRIVED':
    case 'ACTIVE':
      return {
        label: props.label || s.replace(/_/g, ' '),
        variant: 'default' as const,
        classes: 'bg-emerald-50 text-emerald-800 border-transparent dark:bg-emerald-500/10 dark:text-emerald-300'
      }
    case 'PENDING':
    case 'PAYMENT_PENDING':
    case 'SCHEDULED':
      return {
        label: props.label || s.replace(/_/g, ' '),
        variant: 'outline' as const,
        classes: 'bg-amber-50 text-amber-800 border-transparent dark:bg-amber-500/10 dark:text-amber-300'
      }
    case 'CANCELLED':
    case 'PAYMENT_FAILED':
    case 'EXPIRED':
    case 'INACTIVE':
      return {
        label: props.label || s.replace(/_/g, ' '),
        variant: 'destructive' as const,
        classes: 'bg-red-50 text-red-800 border-transparent dark:bg-red-500/10 dark:text-red-300'
      }
    case 'DELAYED':
    case 'MAINTENANCE':
      return {
        label: props.label || s.replace(/_/g, ' '),
        variant: 'secondary' as const,
        classes: 'bg-orange-50 text-orange-800 border-transparent dark:bg-orange-500/10 dark:text-orange-300'
      }
    case 'IN_TRANSIT':
    case 'REFUNDED':
    default:
      return {
        label: props.label || s.replace(/_/g, ' '),
        variant: 'secondary' as const,
        classes: 'bg-sky-50 text-sky-800 border-transparent dark:bg-sky-500/10 dark:text-sky-300'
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
