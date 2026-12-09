<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { adminApi } from '@/api/admin'
import { ApiError } from '@/api/http'
import type { AuditItem } from '@/api/types'

const items = ref<AuditItem[]>([])
const total = ref(0)
const page = ref(1)
const pageSize = 50
const error = ref('')
const loading = ref(false)

function formatDate(value: string): string {
  return new Intl.DateTimeFormat('zh-CN', { dateStyle: 'short', timeStyle: 'medium' }).format(
    new Date(value),
  )
}

async function load() {
  loading.value = true
  error.value = ''
  try {
    const result = await adminApi.audit(page.value, pageSize)
    items.value = result.items
    total.value = result.total
  } catch (err) {
    error.value = err instanceof ApiError ? err.message : '审计日志加载失败。'
  } finally {
    loading.value = false
  }
}

onMounted(load)
</script>

<template>
  <section>
    <h1 class="admin-page-title">审计</h1>
    <p class="form-sub">登录、改密、应用变更、积分调整和卡密操作。</p>

    <p v-if="error" class="form-error">{{ error }}</p>
    <p v-if="loading" class="muted">正在读取…</p>

    <table v-else class="admin-table" style="margin-top: 24px">
      <thead>
        <tr><th>时间</th><th>动作</th><th>对象</th><th>操作者</th></tr>
      </thead>
      <tbody>
        <tr v-for="item in items" :key="item.id">
          <td>{{ formatDate(item.createdAt) }}</td>
          <td class="mono">{{ item.action }}</td>
          <td class="mono">
            {{ item.targetType || '—' }}<span v-if="item.targetId"> · {{ item.targetId }}</span>
          </td>
          <td class="mono">{{ item.actorUserId || '系统' }}</td>
        </tr>
        <tr v-if="!items.length">
          <td colspan="4" class="muted">还没有审计记录。</td>
        </tr>
      </tbody>
    </table>

    <div class="admin-pager">
      <button class="btn btn-quiet" type="button" :disabled="page <= 1" @click="page--; load()">
        上一页
      </button>
      <span>第 {{ page }} 页 · 共 {{ total }} 条</span>
      <button
        class="btn btn-quiet"
        type="button"
        :disabled="page * pageSize >= total"
        @click="page++; load()"
      >
        下一页
      </button>
    </div>
  </section>
</template>
