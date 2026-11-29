<script setup>
defineProps({
  title: {
    type: String,
    default: 'Chưa có dữ liệu'
  },
  description: {
    type: String,
    default: ''
  }
})
</script>

<template>
  <div class="relative overflow-hidden rounded-2xl border border-dashed border-input bg-card p-8 sm:p-12 text-center flex flex-col items-center justify-center gap-3">
    <div class="absolute inset-0 vb-dots opacity-60 [mask-image:radial-gradient(ellipse_at_center,#000_20%,transparent_70%)]" aria-hidden="true"></div>
    <div class="relative w-12 h-12 rounded-2xl bg-background border border-border shadow-xs flex items-center justify-center text-muted-foreground mb-1">
      <slot name="icon">
        <svg class="w-6 h-6" fill="none" stroke="currentColor" viewBox="0 0 24 24" aria-hidden="true">
          <path stroke-linecap="round" stroke-linejoin="round" stroke-width="1.5" d="M20 13V6a2 2 0 00-2-2H6a2 2 0 00-2 2v7m16 0v5a2 2 0 01-2 2H6a2 2 0 01-2-2v-5m16 0h-2.586a1 1 0 00-.707.293l-2.414 2.414a1 1 0 01-.707.293h-3.172a1 1 0 01-.707-.293l-2.414-2.414A1 1 0 006.586 13H4"/>
        </svg>
      </slot>
    </div>

    <h3 class="relative text-base font-bold tracking-[-0.01em] text-foreground">{{ title }}</h3>
    <p v-if="description" class="relative text-sm text-muted-foreground max-w-sm mx-auto leading-relaxed">
      {{ description }}
    </p>

    <div v-if="$slots.action" class="relative pt-2">
      <slot name="action" />
    </div>
  </div>
</template>
