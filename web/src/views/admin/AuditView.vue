<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { adminApi } from '@/api/admin'
import { ApiError } from '@/api/http'
import type { AuditItem } from '@/api/types'

const items = ref<AuditItem[]>([])
const total = ref(0)
const page = ref(1)
const pageSize = 50
const loading = ref(false)

function formatDate(value: string): string {
  return new Intl.DateTimeFormat('zh-CN', { dateStyle: 'short', timeStyle: 'medium' }).format(
    new Date(value),
  )
}

async function load() {
  loading.value = true
  try {
    const result = await adminApi.audit(page.value, pageSize)
    items.value = result.items
    total.value = result.total
  } catch (err) {
    ElMessage.error(err instanceof ApiError ? err.message : '审计日志加载失败。')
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

    <el-table v-loading="loading" :data="items" empty-text="还没有审计记录。">
      <el-table-column label="时间" min-width="150">
        <template #default="{ row }">{{ formatDate(row.createdAt) }}</template>
      </el-table-column>
      <el-table-column label="动作" min-width="150">
        <template #default="{ row }">
          <span class="mono">{{ row.action }}</span>
        </template>
      </el-table-column>
      <el-table-column label="对象" min-width="180">
        <template #default="{ row }">
          <span class="mono">
            {{ row.targetType || '—' }}<template v-if="row.targetId"> · {{ row.targetId }}</template>
          </span>
        </template>
      </el-table-column>
      <el-table-column label="操作者" min-width="160">
        <template #default="{ row }">
          <span class="mono">{{ row.actorUserId || '系统' }}</span>
        </template>
      </el-table-column>
    </el-table>

    <el-pagination
      v-model:current-page="page"
      class="admin-pager"
      layout="total, prev, pager, next"
      :page-size="pageSize"
      :total="total"
      @current-change="load"
    />
  </section>
</template>
