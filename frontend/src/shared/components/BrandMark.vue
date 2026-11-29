<script setup lang="ts">
withDefaults(defineProps<{ size?: number; inverted?: boolean }>(), { size: 30, inverted: false })
</script>

<template>
  <svg :width="size" :height="size" viewBox="0 0 30 30" aria-hidden="true" class="shrink-0">
    <rect width="30" height="30" rx="9" :class="inverted ? 'fill-background' : 'fill-foreground'" />
    <path
      d="M8 11 L15 20 L22 11"
      stroke-width="2.6"
      fill="none"
      stroke-linecap="round"
      stroke-linejoin="round"
      :class="inverted ? 'stroke-foreground' : 'stroke-background'"
    />
    <circle cx="22" cy="11" r="2.4" class="fill-primary" />
  </svg>
</template>
