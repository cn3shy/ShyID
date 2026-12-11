<script setup lang="ts">
import { onMounted, reactive, ref, watch } from 'vue'
import { useRoute } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { adminApi } from '@/api/admin'
import { ApiError } from '@/api/http'
import type { AdminApp, AdminClient } from '@/api/types'

const route = useRoute()
const apps = ref<AdminApp[]>([])
const clients = ref<AdminClient[]>([])
const selectedAppId = ref('')
const secret = ref('')
const loading = ref(false)
const creating = ref(false)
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
  try {
    clients.value = await adminApi.clients(selectedAppId.value)
  } catch (err) {
    ElMessage.error(err instanceof ApiError ? err.message : '客户端列表加载失败。')
  } finally {
    loading.value = false
  }
}

async function create() {
  if (!selectedAppId.value) {
    return
  }
  creating.value = true
  try {
    const result = await adminApi.createClient(selectedAppId.value, {
      clientName: form.clientName.trim(),
      kind: form.kind,
      redirectUris: splitValues(form.redirectUris),
      scopes: splitValues(form.scopes),
    })
    form.clientName = ''
    await loadClients()
    if (result.clientSecret) {
      await ElMessageBox.alert(result.clientSecret, 'client secret 只显示一次', {
        confirmButtonText: '我已保存',
      })
    }
  } catch (err) {
    ElMessage.error(err instanceof ApiError ? err.message : '创建客户端失败。')
  } finally {
    creating.value = false
  }
}

async function toggle(client: AdminClient) {
  try {
    await adminApi.setClientEnabled(selectedAppId.value, client.clientId, !client.enabled)
    await loadClients()
  } catch (err) {
    ElMessage.error(err instanceof ApiError ? err.message : '操作失败。')
  }
}

watch(selectedAppId, loadClients)

onMounted(async () => {
  try {
    await loadApps()
    await loadClients()
  } catch (err) {
    ElMessage.error(err instanceof ApiError ? err.message : '应用列表加载失败。')
  }
})
</script>

<template>
  <section>
    <h1 class="admin-page-title">客户端</h1>
    <p class="form-sub">创建机密 / 公开 / 服务客户端；协议字段只存在 SAS 注册表。</p>

    <el-form inline class="admin-toolbar">
      <el-form-item label="Shy港">
        <el-select v-model="selectedAppId" style="width: 260px">
          <el-option
            v-for="app in apps"
            :key="app.id"
            :label="`${app.name}（${app.id}）`"
            :value="app.id"
          />
        </el-select>
      </el-form-item>
    </el-form>

    <el-form inline class="admin-toolbar" @submit.prevent="create">
      <el-form-item label="名称" required>
        <el-input v-model="form.clientName" maxlength="200" style="width: 180px" />
      </el-form-item>
      <el-form-item label="类型">
        <el-select v-model="form.kind" style="width: 160px">
          <el-option label="WEB（BFF）" value="WEB" />
          <el-option label="PUBLIC（SPA）" value="PUBLIC" />
          <el-option label="SERVICE" value="SERVICE" />
        </el-select>
      </el-form-item>
      <el-form-item label="回调地址">
        <el-input
          v-model="form.redirectUris"
          placeholder="http://localhost:3000/callback"
          style="width: 240px"
        />
      </el-form-item>
      <el-form-item label="Scopes">
        <el-input v-model="form.scopes" placeholder="openid profile" style="width: 180px" />
      </el-form-item>
      <el-form-item>
        <el-button type="primary" native-type="submit" :disabled="!selectedAppId" :loading="creating">
          创建客户端
        </el-button>
      </el-form-item>
    </el-form>

    <el-table
      v-loading="loading"
      :data="clients"
      empty-text="这个 Shy港还没有客户端。"
    >
      <el-table-column label="client_id" min-width="180">
        <template #default="{ row }">
          <span class="mono">{{ row.clientId }}</span>
        </template>
      </el-table-column>
      <el-table-column prop="clientName" label="名称" min-width="140" />
      <el-table-column prop="kind" label="类型" width="110" />
      <el-table-column label="状态" width="110">
        <template #default="{ row }">
          <el-tag size="small" :type="row.enabled ? 'success' : 'danger'">
            {{ row.enabled ? '已启用' : '已停用' }}
          </el-tag>
        </template>
      </el-table-column>
      <el-table-column label="操作" width="110" fixed="right">
        <template #default="{ row }">
          <el-button size="small" @click="toggle(row as AdminClient)">
            {{ row.enabled ? '停用' : '启用' }}
          </el-button>
        </template>
      </el-table-column>
    </el-table>
  </section>
</template>
