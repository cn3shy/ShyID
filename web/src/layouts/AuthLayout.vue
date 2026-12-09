<script setup lang="ts">
import BrandWindow from '@/components/BrandWindow.vue'
</script>

<template>
  <div class="auth-grid">
    <BrandWindow />
    <section class="form-pane">
      <div class="form-panel">
        <slot />
      </div>
    </section>
  </div>
</template>
