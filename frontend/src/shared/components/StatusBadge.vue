<template>
  <UiStatusBadge :status="status" :label="label || status" :class="props.class" />
</template>

<script setup lang="ts">
import UiStatusBadge from '@/components/ui/badge/StatusBadge.vue'

const props = withDefaults(
  defineProps<{
    status: string
    label?: string
    class?: any
  }>(),
  {
    label: '',
  }
)
</script>
