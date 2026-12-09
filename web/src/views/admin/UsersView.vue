<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { adminApi } from '@/api/admin'
import { ApiError } from '@/api/http'
import type { AdminUser } from '@/api/types'

const users = ref<AdminUser[]>([])
const total = ref(0)
const page = ref(1)
const pageSize = 20
const query = ref('')
const loading = ref(false)
const error = ref('')
const temporaryPassword = ref('')

function formatDate(value: string | null): string {
  if (!value) {
    return '—'
  }
  return new Intl.DateTimeFormat('zh-CN', { dateStyle: 'short', timeStyle: 'short' }).format(
    new Date(value),
  )
}

async function load() {
  error.value = ''
  loading.value = true
  try {
    const result = await adminApi.users(query.value, page.value, pageSize)
    users.value = result.items
    total.value = result.total
  } catch (err) {
    error.value = err instanceof ApiError ? err.message : '用户列表加载失败。'
  } finally {
    loading.value = false
  }
}

async function toggleStatus(user: AdminUser) {
  const next = user.status === 'ACTIVE' ? 'DISABLED' : 'ACTIVE'
  if (next === 'DISABLED' && !window.confirm(`禁用「${user.username}」并撤销其所有会话？`)) {
    return
  }
  error.value = ''
  try {
    await adminApi.updateUser(user.id, { status: next })
    await load()
  } catch (err) {
    error.value = err instanceof ApiError ? err.message : '操作失败。'
  }
}

async function resetPassword(user: AdminUser) {
  if (!window.confirm(`为「${user.username}」生成一次性临时密码？`)) {
    return
  }
  error.value = ''
  temporaryPassword.value = ''
  try {
    const result = await adminApi.resetPassword(user.id)
    temporaryPassword.value = result.temporaryPassword
    await load()
  } catch (err) {
    error.value = err instanceof ApiError ? err.message : '操作失败。'
  }
}

function search() {
  page.value = 1
  void load()
}

onMounted(load)
</script>

<template>
  <section>
    <h1 class="admin-page-title">Shy友（用户）</h1>
    <p class="form-sub">搜索用户、查看角色与状态、生成一次性临时密码。</p>

    <form class="admin-toolbar" @submit.prevent="search">
      <div class="field">
        <label for="userQuery">搜索</label>
        <input id="userQuery" v-model="query" placeholder="用户名 / 显示名 / 邮箱" />
      </div>
      <button class="btn btn-beacon" type="submit">搜索</button>
    </form>

    <p v-if="error" class="form-error" role="alert">{{ error }}</p>
    <p v-if="temporaryPassword" class="admin-message" role="status">
      临时密码只显示一次：<code>{{ temporaryPassword }}</code>
    </p>

    <p v-if="loading" class="muted">正在读取…</p>

    <table v-else class="admin-table">
      <thead>
        <tr>
          <th>用户名</th><th>显示名</th><th>角色</th><th>状态</th><th>最后登录</th><th>操作</th>
        </tr>
      </thead>
      <tbody>
        <tr v-for="user in users" :key="user.id">
          <td class="mono">{{ user.username }}</td>
          <td>{{ user.displayName }}</td>
          <td>{{ user.role }}</td>
          <td :class="user.status === 'ACTIVE' ? 'status-on' : 'status-off'">{{ user.status }}</td>
          <td>{{ formatDate(user.lastLoginAt) }}</td>
          <td>
            <div class="admin-actions">
              <button class="btn btn-quiet" type="button" @click="toggleStatus(user)">
                {{ user.status === 'ACTIVE' ? '禁用' : '启用' }}
              </button>
              <button class="btn btn-quiet" type="button" @click="resetPassword(user)">
                临时密码
              </button>
            </div>
          </td>
        </tr>
        <tr v-if="!users.length">
          <td colspan="6" class="muted">还没有 Shy友。创建邀请码，邀请第一个 Shy友。</td>
        </tr>
      </tbody>
    </table>

    <div class="admin-pager">
      <button class="btn btn-quiet" type="button" :disabled="page <= 1" @click="page--; load()">
        上一页
      </button>
      <span>第 {{ page }} 页 · 共 {{ total }} 位 Shy友</span>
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
