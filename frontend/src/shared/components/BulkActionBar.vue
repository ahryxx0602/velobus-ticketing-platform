<script setup lang="ts">
import { Button } from '@/components/ui/button'
import { X } from 'lucide-vue-next'

const props = withDefaults(
  defineProps<{
    selectedCount: number
    itemLabel?: string
  }>(),
  {
    itemLabel: 'mục',
  }
)

const emit = defineEmits<{
  (e: 'clear'): void
}>()
</script>

<template>
  <div
    v-if="props.selectedCount > 0"
    data-testid="bulk-action-bar"
    class="bg-card border border-border rounded-xl px-4 py-2.5 shadow-sm flex flex-wrap items-center justify-between gap-3"
  >
    <div class="flex items-center gap-2 text-xs">
      <span class="text-foreground font-medium">
        Đã chọn
        <strong class="font-mono text-primary font-bold">{{ props.selectedCount }}</strong>
        {{ props.itemLabel }}
      </span>
      <Button
        variant="ghost"
        size="sm"
        class="h-7 px-2 text-xs gap-1 text-muted-foreground hover:text-foreground"
        data-testid="bulk-action-clear"
        @click="emit('clear')"
      >
        <X class="w-3.5 h-3.5" />
        <span>Bỏ chọn</span>
      </Button>
    </div>

    <div class="flex flex-wrap items-center gap-2">
      <slot />
    </div>
  </div>
</template>
