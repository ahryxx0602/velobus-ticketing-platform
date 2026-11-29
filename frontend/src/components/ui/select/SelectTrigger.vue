<script setup lang="ts">
import { SelectTrigger, type SelectTriggerProps } from 'reka-ui'
import { ChevronDown } from 'lucide-vue-next'
import { cn } from '@/lib/utils'

const props = defineProps<SelectTriggerProps & { class?: any }>()
</script>

<template>
  <SelectTrigger
    v-bind="props"
    :class="
      cn(
        'flex h-10 w-full items-center justify-between gap-2 rounded-md border border-input bg-background px-3 py-2 text-sm text-foreground shadow-xs placeholder:text-muted-foreground hover:border-muted-foreground/40 focus:outline-none focus:border-primary focus:ring-4 focus:ring-primary/15 data-[state=open]:border-primary disabled:cursor-not-allowed disabled:opacity-50 transition-[border-color,box-shadow] duration-200 [&>span]:line-clamp-1',
        props.class
      )
    "
  >
    <slot />
    <ChevronDown class="h-4 w-4 opacity-50 shrink-0" />
  </SelectTrigger>
</template>
