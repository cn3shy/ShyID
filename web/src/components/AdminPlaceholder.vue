<script setup lang="ts">
defineProps<{ title: string; description: string }>()
</script>

<template>
  <section>
    <h1 class="admin-title">{{ title }}</h1>
    <p class="form-sub">{{ description }}</p>
    <p class="admin-note">这个页面会在 S1-M2 接入真实数据；当前先保留管理台骨架。</p>
  </section>
</template>

<style scoped>
.admin-title {
  font-family: var(--font-display);
  font-size: 30px;
  font-weight: 400;
}

.admin-note {
  margin-top: var(--space-5);
  padding: var(--space-4);
  border-left: 2px solid var(--color-beacon);
  background: rgba(217, 85, 126, 0.06);
  color: var(--color-silt);
  font-size: 13px;
}
</style>
