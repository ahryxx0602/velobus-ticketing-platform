<script setup>
import { Search, X } from 'lucide-vue-next'

defineProps({
  modelValue: {
    type: String,
    default: ''
  },
  searchPlaceholder: {
    type: String,
    default: 'Tìm kiếm nhanh...'
  },
  showSearch: {
    type: Boolean,
    default: true
  }
})

const emit = defineEmits(['update:modelValue', 'search', 'clear'])

function handleInput(e) {
  emit('update:modelValue', e.target.value)
  emit('search', e.target.value)
}

function handleClear() {
  emit('update:modelValue', '' )
  emit('clear')
}
</script>

<template>
  <div class="mb-4 flex flex-col lg:flex-row lg:items-center justify-between gap-3">
    <div class="flex flex-1 flex-col sm:flex-row items-stretch sm:items-center gap-2.5">
      <div v-if="showSearch" class="relative flex-1 max-w-md">
        <Search class="w-4 h-4 text-muted-foreground absolute left-3.5 top-1/2 -translate-y-1/2 pointer-events-none" aria-hidden="true" />

        <input
          type="text"
          :value="modelValue"
          @input="handleInput"
          :placeholder="searchPlaceholder"
          :aria-label="searchPlaceholder"
          class="w-full h-10 pl-10 pr-9 bg-background border border-input rounded-md text-sm text-foreground shadow-xs placeholder:text-muted-foreground/80 hover:border-muted-foreground/40 focus:outline-none focus:border-primary focus:ring-4 focus:ring-primary/15 transition-[border-color,box-shadow]"
        />

        <button
          v-if="modelValue"
          type="button"
          @click="handleClear"
          class="absolute right-2 top-1/2 -translate-y-1/2 rounded-md p-1.5 text-muted-foreground hover:bg-muted hover:text-foreground"
          title="Xóa tìm kiếm"
          aria-label="Xóa tìm kiếm"
        >
          <X class="w-3.5 h-3.5" />
        </button>
      </div>

      <div v-if="$slots.filters" class="flex flex-wrap items-center gap-2">
        <slot name="filters" />
      </div>
    </div>

    <div class="flex items-center gap-2.5 flex-shrink-0 self-end lg:self-auto">
      <slot name="secondary" />
      <slot name="primary" />
    </div>
  </div>
</template>
