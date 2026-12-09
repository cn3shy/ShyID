<script setup lang="ts">
import { onMounted, ref } from 'vue'
import AccountLayout from '@/layouts/AccountLayout.vue'
import { sessionsApi } from '@/api/sessions'
import { ApiError } from '@/api/http'
import type { SessionInfo } from '@/api/types'

const sessions = ref<SessionInfo[]>([])
const error = ref('')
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

async function load() {
  error.value = ''
  loading.value = true
  try {
    sessions.value = await sessionsApi.list()
  } catch (err) {
    error.value = err instanceof ApiError ? err.message : '设备列表加载失败。'
  } finally {
    loading.value = false
  }
}

async function revoke(session: SessionInfo) {
  if (!window.confirm('撤销这台设备上的登录？')) {
    return
  }
  error.value = ''
  try {
    await sessionsApi.revoke(session.id)
    await load()
    if (session.current) {
      window.location.href = '/login'
    }
  } catch (err) {
    error.value = err instanceof ApiError ? err.message : '撤销失败，请稍后再试。'
  }
}

async function revokeOthers() {
  if (!window.confirm('撤销除当前设备外的所有登录？')) {
    return
  }
  error.value = ''
  try {
    await sessionsApi.revokeAllOthers()
    await load()
  } catch (err) {
    if (err instanceof ApiError && err.code === 'reauthentication_required') {
      error.value = '为了安全，请重新登录后再撤销其他设备。'
    } else {
      error.value = err instanceof ApiError ? err.message : '撤销失败，请稍后再试。'
    }
  }
}

onMounted(load)
</script>

<template>
  <AccountLayout>
    <section class="identity-band sessions-head">
      <div>
        <h1>登录设备</h1>
        <p class="form-sub">这些设备正在使用你的 ShyID。</p>
      </div>
      <button class="btn btn-quiet" type="button" @click="revokeOthers">撤销其他设备</button>
    </section>

    <p v-if="error" class="form-error" role="alert">{{ error }}</p>
    <p v-if="loading" class="muted">正在读取设备…</p>

    <ul v-if="sessions.length" class="session-list">
      <li v-for="session in sessions" :key="session.id" class="session-row">
        <div>
          <p class="session-agent">
            {{ shortAgent(session.userAgent) }}
            <span v-if="session.current" class="current-dot">当前设备</span>
          </p>
          <p class="muted small">
            登录于 {{ formatTime(session.createdAt) }} · 最近活动 {{ formatTime(session.lastAccessedAt) }}
          </p>
        </div>
        <button
          v-if="!session.current"
          class="btn btn-danger"
          type="button"
          @click="revoke(session)"
        >
          撤销
        </button>
        <span v-else class="pill">在岸</span>
      </li>
    </ul>

    <p v-else-if="!loading" class="muted">还没有其他设备登录你的 ShyID。</p>
  </AccountLayout>
</template>

<style scoped>
.sessions-head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: var(--space-4);
}

.session-list {
  margin: var(--space-4) 0 0;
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

.current-dot {
  color: var(--color-jade);
  font-size: 12px;
  font-weight: 400;
}
</style>
