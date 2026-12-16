<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { ElMessage } from 'element-plus'
import PageHeader from '@/components/PageHeader.vue'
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
    <PageHeader title="审计" description="登录、改密、应用授权与管理操作记录。" />

    <div class="table-wrap">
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
    </div>

    <el-pagination
      v-model:current-page="page"
      class="workspace-pager"
      layout="total, prev, pager, next"
      :page-size="pageSize"
      :total="total"
      @current-change="load"
    />
  </section>
</template>
