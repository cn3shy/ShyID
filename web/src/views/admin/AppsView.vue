<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { adminApi } from '@/api/admin'
import { ApiError } from '@/api/http'
import type { AdminApp } from '@/api/types'

const apps = ref<AdminApp[]>([])
const error = ref('')
const loading = ref(false)
const form = reactive({ id: '', name: '', type: 'THIRD_PARTY' })

async function load() {
  error.value = ''
  loading.value = true
  try {
    apps.value = await adminApi.apps()
  } catch (err) {
    error.value = err instanceof ApiError ? err.message : '应用列表加载失败。'
  } finally {
    loading.value = false
  }
}

async function create() {
  error.value = ''
  try {
    await adminApi.createApp({
      id: form.id.trim() || undefined,
      name: form.name.trim(),
      type: form.type,
    })
    form.id = ''
    form.name = ''
    await load()
  } catch (err) {
    error.value = err instanceof ApiError ? err.message : '创建应用失败。'
  }
}

async function toggle(app: AdminApp) {
  const next = app.status === 'ACTIVE' ? 'DISABLED' : 'ACTIVE'
  if (next === 'DISABLED' && !window.confirm(`停用「${app.name}」？`)) {
    return
  }
  error.value = ''
  try {
    await adminApi.updateApp(app.id, { status: next })
    await load()
  } catch (err) {
    error.value = err instanceof ApiError ? err.message : '操作失败。'
  }
}

onMounted(load)
</script>

<template>
  <section>
    <h1 class="admin-page-title">Shy港（应用）</h1>
    <p class="form-sub">注册应用、查看停靠编号、启停接入。</p>

    <p v-if="error" class="form-error" role="alert">{{ error }}</p>

    <form class="admin-form" @submit.prevent="create">
      <div class="field">
        <label for="appId">应用 ID（可选）</label>
        <input id="appId" v-model="form.id" placeholder="留空自动生成" maxlength="32" />
      </div>
      <div class="field">
        <label for="appName">名称</label>
        <input id="appName" v-model="form.name" required maxlength="64" />
      </div>
      <div class="field">
        <label for="appType">类型</label>
        <select id="appType" v-model="form.type">
          <option value="THIRD_PARTY">第三方</option>
          <option value="FIRST_PARTY">自有</option>
          <option value="SERVICE">服务型</option>
        </select>
      </div>
      <button class="btn btn-beacon" type="submit">创建 Shy港</button>
    </form>

    <p v-if="loading" class="muted" style="margin-top: 24px">正在读取…</p>

    <table v-else class="admin-table" style="margin-top: 24px">
      <thead>
        <tr><th>应用</th><th>停靠编号</th><th>类型</th><th>状态</th><th>操作</th></tr>
      </thead>
      <tbody>
        <tr v-for="app in apps" :key="app.id">
          <td>
            <strong>{{ app.name }}</strong>
            <span class="mono muted" style="margin-left: 8px">{{ app.id }}</span>
          </td>
          <td class="mono">{{ app.dockNo }}</td>
          <td>{{ app.type }}</td>
          <td :class="app.status === 'ACTIVE' ? 'status-on' : 'status-off'">{{ app.status }}</td>
          <td>
            <div class="admin-actions">
              <button class="btn btn-quiet" type="button" @click="toggle(app)">
                {{ app.status === 'ACTIVE' ? '停用' : '启用' }}
              </button>
              <RouterLink class="btn btn-quiet" :to="{ name: 'admin-clients', query: { appId: app.id } }">
                客户端
              </RouterLink>
            </div>
          </td>
        </tr>
        <tr v-if="!apps.length">
          <td colspan="5" class="muted">还没有 Shy港。</td>
        </tr>
      </tbody>
    </table>
  </section>
</template>
