<script setup lang="ts">
import { ref, watch } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { adminApi } from '@/api/admin'
import { developerApi } from '@/api/developer'
import { ApiError } from '@/api/http'
import type { AppJoinRequest } from '@/api/types'

const props = defineProps<{
  appId: string
  mode: 'developer' | 'admin'
}>()

const emit = defineEmits<{
  approved: []
  count: [value: number]
}>()

const requests = ref<AppJoinRequest[]>([])
const loading = ref(false)
const reviewingId = ref<number | null>(null)

function formatDate(value: string): string {
  return new Intl.DateTimeFormat('zh-CN', {
    dateStyle: 'short',
    timeStyle: 'short',
  }).format(new Date(value))
}

async function load() {
  if (!props.appId) {
    requests.value = []
    emit('count', 0)
    return
  }
  loading.value = true
  try {
    requests.value = props.mode === 'admin'
      ? await adminApi.joinRequests(props.appId)
      : await developerApi.joinRequests(props.appId)
    emit('count', requests.value.length)
  } catch (err) {
    ElMessage.error(err instanceof ApiError ? err.message : '待审批申请加载失败。')
  } finally {
    loading.value = false
  }
}

async function review(request: AppJoinRequest, decision: 'APPROVED' | 'REJECTED') {
  const action = decision === 'APPROVED' ? '批准' : '拒绝'
  try {
    await ElMessageBox.confirm(
      `${action}「${request.displayName}（@${request.username}）」的加入申请？`,
      `${action}申请`,
      { type: decision === 'APPROVED' ? 'info' : 'warning' },
    )
  } catch {
    return
  }

  reviewingId.value = request.id
  try {
    if (props.mode === 'admin') {
      await adminApi.reviewJoinRequest(props.appId, request.id, decision)
    } else {
      await developerApi.reviewJoinRequest(props.appId, request.id, decision)
    }
    ElMessage.success(decision === 'APPROVED' ? '申请已批准，成员已加入。' : '申请已拒绝。')
    await load()
    if (decision === 'APPROVED') {
      emit('approved')
    }
  } catch (err) {
    ElMessage.error(err instanceof ApiError ? err.message : `${action}申请失败。`)
  } finally {
    reviewingId.value = null
  }
}

watch(() => [props.appId, props.mode], () => {
  void load()
}, { immediate: true })

defineExpose({ reload: load })
</script>

<template>
  <div>
    <div class="request-toolbar">
      <p class="muted small">
        这里只显示主动申请加入当前应用的 ShyID 用户。
      </p>
      <el-button size="small" :loading="loading" @click="load">刷新</el-button>
    </div>

    <el-table v-loading="loading" :data="requests" empty-text="暂无待审批申请。">
      <el-table-column label="申请人" min-width="210">
        <template #default="{ row }">
          <div class="request-user">
            <img v-if="row.avatarUrl" class="request-avatar" :src="row.avatarUrl" alt="">
            <span v-else class="request-avatar request-avatar--empty">
              {{ row.displayName.slice(0, 1) }}
            </span>
            <div>
              <strong>{{ row.displayName }}</strong>
              <span class="mono muted request-username">@{{ row.username }}</span>
            </div>
          </div>
        </template>
      </el-table-column>
      <el-table-column label="申请说明" min-width="230">
        <template #default="{ row }">
          <span :class="{ muted: !row.note }">{{ row.note || '未填写说明' }}</span>
        </template>
      </el-table-column>
      <el-table-column label="申请时间" width="160">
        <template #default="{ row }">{{ formatDate(row.createdAt) }}</template>
      </el-table-column>
      <el-table-column label="操作" width="170" fixed="right">
        <template #default="{ row }">
          <el-button
            size="small"
            type="primary"
            :loading="reviewingId === row.id"
            @click="review(row as AppJoinRequest, 'APPROVED')"
          >
            批准
          </el-button>
          <el-button
            size="small"
            plain
            :disabled="reviewingId === row.id"
            @click="review(row as AppJoinRequest, 'REJECTED')"
          >
            拒绝
          </el-button>
        </template>
      </el-table-column>
    </el-table>
  </div>
</template>

<style scoped>
.request-toolbar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  margin-bottom: 12px;
}

.request-toolbar p {
  margin: 0;
}

.request-user {
  display: flex;
  align-items: center;
  gap: 10px;
}

.request-user > div {
  display: flex;
  min-width: 0;
  flex-direction: column;
  gap: 2px;
}

.request-avatar {
  width: 34px;
  height: 34px;
  border: 1px solid var(--color-line);
  border-radius: 50%;
  object-fit: cover;
  flex: none;
}

.request-avatar--empty {
  display: grid;
  place-items: center;
  background: rgba(217, 85, 126, 0.12);
  color: var(--color-rose);
  font-size: 13px;
}

.request-username {
  font-size: 12px;
}
</style>
