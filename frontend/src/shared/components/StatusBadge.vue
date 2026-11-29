<template>
  <span
    class="inline-flex items-center gap-1.5 px-2.5 py-1 rounded-full text-xs font-semibold leading-none whitespace-nowrap"
    :class="badgeStyle"
  >
    <span class="w-1.5 h-1.5 rounded-full shrink-0 bg-current"></span>
    <span>{{ label || status }}</span>
  </span>
</template>

<script setup>
import { computed } from 'vue'

const props = defineProps({
  status: {
    type: String,
    required: true,
  },
  label: {
    type: String,
    default: '',
  },
})

const SUCCESS = 'bg-emerald-50 text-emerald-800 dark:bg-emerald-500/10 dark:text-emerald-300'
const INFO = 'bg-blue-50 text-blue-800 dark:bg-blue-500/10 dark:text-blue-300'
const WARNING = 'bg-amber-50 text-amber-800 dark:bg-amber-500/10 dark:text-amber-300'
const DANGER = 'bg-rose-50 text-rose-800 dark:bg-rose-500/10 dark:text-rose-300'
const NEUTRAL = 'bg-muted text-muted-foreground'
const REFUND = 'bg-violet-50 text-violet-800 dark:bg-violet-500/10 dark:text-violet-300'

const COLOR_MAP = {
  ACTIVE: SUCCESS,
  CONFIRMED: SUCCESS,
  APPROVED: SUCCESS,
  SUCCESS: SUCCESS,
  SETTLED: SUCCESS,
  SCHEDULED: INFO,
  HELD: WARNING,
  PENDING: WARNING,
  PENDING_APPROVAL: WARNING,
  UNSETTLED: WARNING,
  CANCELLED: DANGER,
  REJECTED: DANGER,
  SUSPENDED: DANGER,
  LOCKED: DANGER,
  EXPIRED: NEUTRAL,
  REFUNDED: REFUND,
}

const badgeStyle = computed(() => COLOR_MAP[props.status] || NEUTRAL)
</script>
