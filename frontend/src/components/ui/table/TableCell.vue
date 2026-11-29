<script setup lang="ts">
import type { HTMLAttributes } from 'vue'
import { cn } from '@/lib/utils'

defineProps<{
  class?: HTMLAttributes['class']
}>()
</script>

<template>
  <td :class="cn('px-4 py-3.5 align-middle text-sm text-foreground [&:has([role=checkbox])]:pr-0', $props.class)">
    <slot />
  </td>
</template>
