<script setup lang="ts">
import { onMounted, reactive, ref, watch } from 'vue'
import { useRoute } from 'vue-router'
import { adminApi } from '@/api/admin'
import { ApiError } from '@/api/http'
import type { AdminApp, AdminClient } from '@/api/types'

const route = useRoute()
const apps = ref<AdminApp[]>([])
const clients = ref<AdminClient[]>([])
const selectedAppId = ref('')
const error = ref('')
const secret = ref('')
const loading = ref(false)
const form = reactive({ clientName: '', kind: 'WEB', redirectUris: '', scopes: 'openid profile' })

function splitValues(value: string): string[] {
  return value
    .split(/[\s,，]+/)
    .map((item) => item.trim())
    .filter(Boolean)
}

async function loadApps() {
  apps.value = await adminApi.apps()
  const fromQuery = typeof route.query.appId === 'string' ? route.query.appId : ''
  selectedAppId.value =
    apps.value.find((app) => app.id === fromQuery)?.id ?? apps.value[0]?.id ?? ''
}

async function loadClients() {
  if (!selectedAppId.value) {
    clients.value = []
    return
  }
  loading.value = true
  error.value = ''
  try {
    clients.value = await adminApi.clients(selectedAppId.value)
  } catch (err) {
    error.value = err instanceof ApiError ? err.message : '客户端列表加载失败。'
  } finally {
    loading.value = false
  }
}

async function create() {
  if (!selectedAppId.value) {
    return
  }
  error.value = ''
  secret.value = ''
  try {
    const result = await adminApi.createClient(selectedAppId.value, {
      clientName: form.clientName.trim(),
      kind: form.kind,
      redirectUris: splitValues(form.redirectUris),
      scopes: splitValues(form.scopes),
    })
    secret.value = result.clientSecret ?? ''
    form.clientName = ''
    await loadClients()
  } catch (err) {
    error.value = err instanceof ApiError ? err.message : '创建客户端失败。'
  }
}

async function toggle(client: AdminClient) {
  error.value = ''
  try {
    await adminApi.setClientEnabled(selectedAppId.value, client.clientId, !client.enabled)
    await loadClients()
  } catch (err) {
    error.value = err instanceof ApiError ? err.message : '操作失败。'
  }
}

watch(selectedAppId, loadClients)

onMounted(async () => {
  try {
    await loadApps()
    await loadClients()
  } catch (err) {
    error.value = err instanceof ApiError ? err.message : '应用列表加载失败。'
  }
})
</script>

<template>
  <section>
    <h1 class="admin-page-title">客户端</h1>
    <p class="form-sub">创建机密 / 公开 / 服务客户端；协议字段只存在 SAS 注册表。</p>

    <div class="admin-toolbar">
      <div class="field">
        <label for="clientApp">Shy港</label>
        <select id="clientApp" v-model="selectedAppId">
          <option v-for="app in apps" :key="app.id" :value="app.id">
            {{ app.name }}（{{ app.id }}）
          </option>
        </select>
      </div>
    </div>

    <p v-if="error" class="form-error" role="alert">{{ error }}</p>
    <p v-if="secret" class="admin-message" role="status">
      client secret 只显示一次：<code>{{ secret }}</code>
    </p>

    <form class="admin-form" @submit.prevent="create">
      <div class="field">
        <label for="clientName">名称</label>
        <input id="clientName" v-model="form.clientName" required maxlength="200" />
      </div>
      <div class="field">
        <label for="clientKind">类型</label>
        <select id="clientKind" v-model="form.kind">
          <option value="WEB">WEB（BFF）</option>
          <option value="PUBLIC">PUBLIC（SPA）</option>
          <option value="SERVICE">SERVICE</option>
        </select>
      </div>
      <div class="field">
        <label for="redirectUris">回调地址</label>
        <input id="redirectUris" v-model="form.redirectUris" placeholder="http://localhost:3000/callback" />
      </div>
      <div class="field">
        <label for="scopes">Scopes</label>
        <input id="scopes" v-model="form.scopes" placeholder="openid profile" />
      </div>
      <button class="btn btn-beacon" type="submit" :disabled="!selectedAppId">创建客户端</button>
    </form>

    <p v-if="loading" class="muted" style="margin-top: 24px">正在读取…</p>

    <table v-else class="admin-table" style="margin-top: 24px">
      <thead>
        <tr><th>client_id</th><th>名称</th><th>类型</th><th>状态</th><th>操作</th></tr>
      </thead>
      <tbody>
        <tr v-for="client in clients" :key="client.clientId">
          <td class="mono">{{ client.clientId }}</td>
          <td>{{ client.clientName }}</td>
          <td>{{ client.kind }}</td>
          <td :class="client.enabled ? 'status-on' : 'status-off'">
            {{ client.enabled ? '已启用' : '已停用' }}
          </td>
          <td>
            <button class="btn btn-quiet" type="button" @click="toggle(client)">
              {{ client.enabled ? '停用' : '启用' }}
            </button>
          </td>
        </tr>
        <tr v-if="!clients.length">
          <td colspan="5" class="muted">这个 Shy港还没有客户端。</td>
        </tr>
      </tbody>
    </table>
  </section>
</template>
