<script setup lang="ts">
defineProps<{
  title: string
  description?: string
}>()
</script>

<template>
  <header class="workspace-page-head">
    <div class="workspace-page-heading">
      <h1 class="workspace-page-title">{{ title }}</h1>
      <p v-if="description" class="workspace-page-description">{{ description }}</p>
    </div>
    <div v-if="$slots.actions" class="workspace-page-actions">
      <slot name="actions" />
    </div>
  </header>
</template>
