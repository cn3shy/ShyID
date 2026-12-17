<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import PageHeader from '@/components/PageHeader.vue'
import { adminApi } from '@/api/admin'
import { ApiError } from '@/api/http'
import type { AuditItem } from '@/api/types'

const targetTypes = [
  'USER',
  'APP',
  'APP_CLIENT',
  'APP_MEMBERSHIP',
  'APP_JOIN_REQUEST',
  'USER_IDENTITY',
  'INVITE',
  'SETTINGS',
  'SESSION',
  'OAUTH_FAMILY',
]

const items = ref<AuditItem[]>([])
const total = ref(0)
const page = ref(1)
const pageSize = 50
const loading = ref(false)
const filters = reactive({
  query: '',
  targetType: '',
  dateRange: [] as Date[],
})

function formatDate(value: string): string {
  return new Intl.DateTimeFormat('zh-CN', { dateStyle: 'short', timeStyle: 'medium' }).format(
    new Date(value),
  )
}

function formatDetail(value: string | null): string {
  if (!value) {
    return '无附加详情'
  }
  try {
    return JSON.stringify(JSON.parse(value), null, 2)
  } catch {
    return value
  }
}

function actorLabel(row: AuditItem): string {
  if (!row.actorUserId) {
    return '系统'
  }
  return row.actorDisplayName || row.actorUsername || row.actorUserId
}

function actorSubline(row: AuditItem): string {
  if (row.actorUsername && row.actorUsername !== actorLabel(row)) {
    return `@${row.actorUsername}`
  }
  return row.actorUserId ? `ID · ${row.actorUserId}` : ''
}

async function load() {
  loading.value = true
  try {
    const range = Array.isArray(filters.dateRange) ? filters.dateRange : []
    const [from, to] = range
    const result = await adminApi.audit({
      query: filters.query,
      targetType: filters.targetType || undefined,
      from: from?.toISOString(),
      to: to?.toISOString(),
      page: page.value,
      pageSize,
    })
    items.value = result.items
    total.value = result.total
  } catch (err) {
    ElMessage.error(err instanceof ApiError ? err.message : '审计日志加载失败。')
  } finally {
    loading.value = false
  }
}

function search() {
  page.value = 1
  void load()
}

function reset() {
  filters.query = ''
  filters.targetType = ''
  filters.dateRange = []
  page.value = 1
  void load()
}

onMounted(load)
</script>

<template>
  <section>
    <PageHeader title="审计" description="检索登录、改密、应用授权与管理操作记录。" />

    <el-form class="workspace-toolbar audit-search" inline @submit.prevent="search">
      <el-form-item label="关键词">
        <el-input
          v-model="filters.query"
          clearable
          maxlength="100"
          style="width: 250px"
          placeholder="动作 / 对象 / 操作者"
          @keydown.enter.prevent="search"
        />
      </el-form-item>
      <el-form-item label="对象类型">
        <el-select
          v-model="filters.targetType"
          clearable
          filterable
          style="width: 190px"
          placeholder="全部"
        >
          <el-option
            v-for="type in targetTypes"
            :key="type"
            :label="type"
            :value="type"
          />
        </el-select>
      </el-form-item>
      <el-form-item label="时间">
        <el-date-picker
          v-model="filters.dateRange"
          type="datetimerange"
          range-separator="至"
          start-placeholder="开始时间"
          end-placeholder="结束时间"
          style="width: 340px"
        />
      </el-form-item>
      <el-form-item>
        <el-button type="primary" native-type="submit" :loading="loading">搜索</el-button>
        <el-button @click="reset">重置</el-button>
      </el-form-item>
    </el-form>

    <div class="table-wrap">
      <el-table v-loading="loading" :data="items" empty-text="没有匹配的审计记录。">
        <el-table-column type="expand" width="44">
          <template #default="{ row }">
            <div class="audit-detail">
              <p v-if="row.detail"><strong>操作详情</strong></p>
              <pre>{{ formatDetail(row.detail) }}</pre>
              <p v-if="row.ipHash" class="mono">IP Hash：{{ row.ipHash }}</p>
            </div>
          </template>
        </el-table-column>
        <el-table-column label="时间" min-width="155">
          <template #default="{ row }">{{ formatDate(row.createdAt) }}</template>
        </el-table-column>
        <el-table-column label="动作" min-width="180">
          <template #default="{ row }">
            <span class="mono">{{ row.action }}</span>
          </template>
        </el-table-column>
        <el-table-column label="对象" min-width="190">
          <template #default="{ row }">
            <span class="mono">
              {{ row.targetType || '—' }}<template v-if="row.targetId"> · {{ row.targetId }}</template>
            </span>
          </template>
        </el-table-column>
        <el-table-column label="操作者" min-width="190">
          <template #default="{ row }">
            <div class="actor-cell">
              <span>{{ actorLabel(row as AuditItem) }}</span>
              <span v-if="actorSubline(row as AuditItem)" class="mono muted">
                {{ actorSubline(row as AuditItem) }}
              </span>
            </div>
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

<style scoped>
.audit-search {
  row-gap: 10px;
}

.actor-cell {
  display: flex;
  flex-direction: column;
  gap: 2px;
  min-width: 0;
}

.actor-cell span {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.audit-detail {
  padding: 8px 14px 8px 48px;
}

.audit-detail p {
  margin: 0 0 8px;
}

.audit-detail pre {
  max-width: 900px;
  margin: 0 0 10px;
  padding: 12px;
  border-radius: 8px;
  background: rgba(39, 35, 45, 0.05);
  font-size: 12px;
  line-height: 1.55;
  white-space: pre-wrap;
  overflow-wrap: anywhere;
}
</style>
