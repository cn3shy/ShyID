<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import PageHeader from '@/components/PageHeader.vue'
import { sessionsApi } from '@/api/sessions'
import { ApiError } from '@/api/http'
import type { SessionInfo } from '@/api/types'

const sessions = ref<SessionInfo[]>([])
const loading = ref(false)

function formatTime(value: string): string {
  return new Intl.DateTimeFormat('zh-CN', {
    dateStyle: 'medium',
    timeStyle: 'short',
  }).format(new Date(value))
}

function shortAgent(value: string | null): string {
  if (!value) {
    return '未知设备'
  }
  if (value.includes('PowerShell')) {
    return 'PowerShell'
  }
  if (value.includes('Firefox')) {
    return 'Firefox'
  }
  if (value.includes('Edg/')) {
    return 'Microsoft Edge'
  }
  if (value.includes('Chrome/')) {
    return 'Chrome'
  }
  if (value.includes('Safari/')) {
    return 'Safari'
  }
  return value.slice(0, 48)
}

function methodLabel(method: string): string {
  const labels: Record<string, string> = {
    pwd: '密码',
    federated: '第三方登录',
    otp: '两步验证',
    recovery: '恢复码',
    passkey: 'Passkey',
  }
  return labels[method] ?? method
}

async function load() {
  loading.value = true
  try {
    sessions.value = await sessionsApi.list()
  } catch (err) {
    ElMessage.error(err instanceof ApiError ? err.message : '设备列表加载失败。')
  } finally {
    loading.value = false
  }
}

async function revoke(session: SessionInfo) {
  try {
    await ElMessageBox.confirm('撤销这台设备上的登录？', '撤销会话', { type: 'warning' })
  } catch {
    return
  }
  try {
    await sessionsApi.revoke(session.id)
    await load()
    if (session.current) {
      window.location.href = '/login'
    }
  } catch (err) {
    ElMessage.error(err instanceof ApiError ? err.message : '撤销失败，请稍后再试。')
  }
}

async function revokeOthers() {
  try {
    await ElMessageBox.confirm('撤销除当前设备外的所有登录？', '撤销其他设备', {
      type: 'warning',
    })
  } catch {
    return
  }
  try {
    await sessionsApi.revokeAllOthers()
    await load()
  } catch (err) {
    if (err instanceof ApiError && err.code === 'reauthentication_required') {
      ElMessage.error('为了安全，请重新登录后再撤销其他设备。')
    } else {
      ElMessage.error(err instanceof ApiError ? err.message : '撤销失败，请稍后再试。')
    }
  }
}

async function logoutAll() {
  try {
    await ElMessageBox.confirm(
      '退出所有 ShyID 会话，并撤销所有应用的授权 Token？',
      '退出全部应用',
      { type: 'warning' },
    )
  } catch {
    return
  }
  try {
    await sessionsApi.logoutAll()
    window.location.href = '/login'
  } catch (err) {
    ElMessage.error(err instanceof ApiError ? err.message : '退出失败，请稍后再试。')
  }
}

onMounted(load)
</script>

<template>
  <PageHeader title="登录设备" description="这些设备正在使用你的 ShyID。">
    <template #actions>
      <el-button @click="revokeOthers">撤销其他设备</el-button>
      <el-button type="danger" plain @click="logoutAll">退出全部应用</el-button>
    </template>
  </PageHeader>

  <div v-loading="loading" class="page-card session-area">
    <template v-if="sessions.length">
      <ul class="session-list">
        <li v-for="session in sessions" :key="session.id" class="session-row">
          <div>
            <p class="session-agent">
              {{ shortAgent(session.userAgent) }}
              <el-tag v-if="session.current" type="success" size="small" effect="plain">
                当前设备
              </el-tag>
            </p>
            <p class="muted small">
              登录于 {{ formatTime(session.createdAt) }} · 最近活动
              {{ formatTime(session.lastAccessedAt) }}
            </p>
            <p class="muted small">
              方式：{{ session.methods.map(methodLabel).join(' + ') || '未知' }}
              <span v-if="session.acr"> · {{ session.acr }}</span>
            </p>
          </div>
          <el-button
            v-if="!session.current"
            type="danger"
            plain
            size="small"
            @click="revoke(session)"
          >
            撤销
          </el-button>
          <el-tag v-else type="success" size="small" effect="plain">在岸</el-tag>
        </li>
      </ul>
    </template>

    <el-empty v-else-if="!loading" description="还没有其他设备登录你的 ShyID。" />
  </div>
</template>

<style scoped>
.session-area {
  min-height: 96px;
}

.session-list {
  margin: 0;
  padding: 0;
  list-style: none;
}

.session-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--space-4);
  padding: var(--space-4) 0;
  border-bottom: 1px solid var(--color-line);
}

.session-agent {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: var(--space-2);
  font-weight: 600;
}

@media (max-width: 720px) {
  .session-row {
    flex-direction: column;
    align-items: stretch;
  }
}
</style>
