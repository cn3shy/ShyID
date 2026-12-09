<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { adminApi } from '@/api/admin'
import type { DashboardStats } from '@/api/types'

const stats = ref<DashboardStats | null>(null)
const error = ref('')

onMounted(async () => {
  try {
    stats.value = await adminApi.dashboard()
  } catch {
    error.value = '概览加载失败。'
  }
})
</script>

<template>
  <section>
    <h1 class="admin-page-title">概览</h1>
    <p class="form-sub">ShyID 当前的身份与接入规模。</p>

    <p v-if="error" class="form-error">{{ error }}</p>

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

    <p class="muted small" style="margin-top: 24px">
      光点、Shine 会员和卡密统计会在 S3 / S4 / S7 接入。
    </p>
  </section>
</template>
