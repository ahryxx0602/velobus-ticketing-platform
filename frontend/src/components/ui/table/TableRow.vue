<script setup lang="ts">
import type { HTMLAttributes } from 'vue'
import { cn } from '@/lib/utils'

defineProps<{
  class?: HTMLAttributes['class']
}>()
</script>

<template>
  <tr :class="cn('border-b border-border/70 last:border-b-0 transition-colors duration-150 hover:bg-muted/60 data-[state=selected]:bg-primary/5', $props.class)">
    <slot />
  </tr>
</template>
