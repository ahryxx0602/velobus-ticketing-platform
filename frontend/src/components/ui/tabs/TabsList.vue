<script setup lang="ts">
import { TabsList, type TabsListProps } from 'reka-ui'
import { cn } from '@/lib/utils'

const props = defineProps<TabsListProps & { class?: any }>()
</script>

<template>
  <TabsList
    :class="cn('inline-flex h-10 items-center justify-center gap-0.5 rounded-[12px] bg-secondary p-1 text-muted-foreground', props.class)"
    v-bind="props"
  >
    <slot />
  </TabsList>
</template>
