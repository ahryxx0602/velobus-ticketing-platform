<script setup>
defineProps({
  title: {
    type: String,
    required: true
  },
  subtitle: {
    type: String,
    default: ''
  },
  breadcrumbs: {
    type: Array,
    default: () => []
  }
})
</script>

<template>
  <div class="mb-6 space-y-2 vb-rise">
    <nav v-if="breadcrumbs && breadcrumbs.length > 0" aria-label="Breadcrumb" class="flex items-center gap-1.5 text-xs text-muted-foreground">
      <template v-for="(crumb, idx) in breadcrumbs" :key="crumb.label">
        <router-link
          v-if="crumb.to"
          :to="crumb.to"
          class="hover:text-foreground transition-colors"
        >
          {{ crumb.label }}
        </router-link>
        <span v-else class="font-medium text-foreground/80">{{ crumb.label }}</span>
        <span v-if="idx < breadcrumbs.length - 1" class="text-muted-foreground/50">/</span>
      </template>
    </nav>

    <div class="flex flex-col sm:flex-row sm:items-end justify-between gap-4">
      <div class="min-w-0">
        <div class="flex flex-wrap items-center gap-3">
          <h1 class="text-2xl sm:text-[28px] font-extrabold tracking-[-0.03em] text-foreground leading-tight">
            {{ title }}
          </h1>
          <slot name="badge" />
        </div>
        <p v-if="subtitle" class="mt-1.5 max-w-2xl text-sm text-muted-foreground leading-relaxed">
          {{ subtitle }}
        </p>
      </div>

      <div v-if="$slots.actions" class="flex flex-wrap items-center gap-2.5 flex-shrink-0">
        <slot name="actions" />
      </div>
    </div>
  </div>
</template>
