<script setup lang="ts">
import type { HTMLAttributes } from 'vue'
import { cn } from '@/lib/utils'

defineProps<{
  class?: HTMLAttributes['class']
}>()
</script>

<template>
  <h3 :class="cn('text-base font-semibold leading-tight tracking-[-0.01em] text-foreground', $props.class)">
    <slot />
  </h3>
</template>
