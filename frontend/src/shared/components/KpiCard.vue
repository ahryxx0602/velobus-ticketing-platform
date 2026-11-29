<script setup>
defineProps({
  label: {
    type: String,
    required: true
  },
  value: {
    type: [String, Number],
    required: true
  },
  unit: {
    type: String,
    default: ''
  },
  subtitle: {
    type: String,
    default: ''
  },
  trend: {
    type: String,
    default: ''
  },
  trendPositive: {
    type: Boolean,
    default: true
  }
})
</script>

<template>
  <div class="group relative flex flex-col gap-3 rounded-2xl border border-border bg-card p-5 shadow-card transition-[border-color,box-shadow] duration-200 hover:border-input hover:shadow-lifted">
    <div class="flex items-center justify-between gap-3">
      <span class="text-[13px] font-medium text-muted-foreground">{{ label }}</span>
      <span
        v-if="trend"
        class="rounded-md px-1.5 py-0.5 text-xs font-bold tabular-nums"
        :class="trendPositive ? 'bg-status-success-bg text-status-success' : 'bg-status-danger-bg text-status-danger'"
      >
        {{ trend }}
      </span>
      <div v-else-if="$slots.icon" class="text-muted-foreground transition-colors group-hover:text-primary">
        <slot name="icon" />
      </div>
    </div>

    <div class="flex items-baseline gap-1.5 text-[28px] font-extrabold leading-none tracking-[-0.03em] text-foreground tabular-nums">
      <span>{{ value }}</span>
      <span v-if="unit" class="text-sm font-semibold tracking-normal text-muted-foreground">{{ unit }}</span>
    </div>

    <p v-if="subtitle" class="text-xs text-muted-foreground leading-relaxed">{{ subtitle }}</p>
  </div>
</template>
