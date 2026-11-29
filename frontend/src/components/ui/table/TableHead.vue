<script setup lang="ts">
import type { HTMLAttributes } from 'vue'
import { cn } from '@/lib/utils'

defineProps<{
  class?: HTMLAttributes['class']
}>()
</script>

<template>
  <th :class="cn('h-11 px-4 text-left align-middle text-[12px] font-semibold text-muted-foreground uppercase tracking-[0.06em] whitespace-nowrap [&:has([role=checkbox])]:pr-0', $props.class)">
    <slot />
  </th>
</template>
