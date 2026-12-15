<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { adminApi } from '@/api/admin'
import type { DashboardStats } from '@/api/types'

const stats = ref<DashboardStats | null>(null)
const loading = ref(true)

onMounted(async () => {
  try {
    stats.value = await adminApi.dashboard()
  } catch {
    ElMessage.error('概览加载失败。')
  } finally {
    loading.value = false
  }
})
</script>

<template>
  <section v-loading="loading">
    <div class="page-head">
      <div>
        <h1 class="admin-page-title">概览</h1>
        <p class="form-sub">ShyID 当前的身份与接入规模。</p>
      </div>
    </div>

    <div v-if="stats" class="stat-row">
      <div class="stat">
        <p class="stat-label">Shy友（用户）</p>
        <p class="stat-value">{{ stats.users }}</p>
      </div>
      <div class="stat">
        <p class="stat-label">Shy港（应用）</p>
        <p class="stat-value">{{ stats.apps }}</p>
      </div>
      <div class="stat">
        <p class="stat-label">客户端</p>
        <p class="stat-value">{{ stats.clients }}</p>
      </div>
    </div>

    <p class="muted small summary-note">
      光点、Shine 会员和卡密统计会在 S3 / S4 / S7 接入。
    </p>
  </section>
</template>

<style scoped>
.summary-note {
  margin-top: var(--space-4);
}
</style>
