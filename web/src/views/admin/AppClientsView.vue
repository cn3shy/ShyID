<script setup lang="ts">
import { computed, onMounted, reactive, ref, watch } from 'vue'
import { useRoute } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { adminApi } from '@/api/admin'
import { scopesApi } from '@/api/scopes'
import { ApiError } from '@/api/http'
import type { AdminApp, AdminClient, OAuthScopeDefinition } from '@/api/types'

const route = useRoute()
const apps = ref<AdminApp[]>([])
const clients = ref<AdminClient[]>([])
const scopeCatalog = ref<OAuthScopeDefinition[]>([])
const selectedAppId = ref('')
const loading = ref(false)
const creating = ref(false)
const editing = ref<AdminClient | null>(null)
const editScopes = ref<string[]>([])
const savingEdit = ref(false)
const form = reactive({
  clientName: '',
  kind: 'WEB' as 'WEB' | 'PUBLIC',
  redirectUris: '',
  scopes: ['openid', 'profile'],
})

const selectedApp = computed(() => apps.value.find((app) => app.id === selectedAppId.value))
const identityScoped = computed(() => selectedApp.value?.identityScopeMode === 'APP')

function splitValues(value: string): string[] {
  return value
    .split(/[\s,，\n]+/)
    .map((item) => item.trim())
    .filter(Boolean)
}

function scopeDisabled(scope: OAuthScopeDefinition): boolean {
  return scope.required || (scope.requiresIdentityScope && !identityScoped.value)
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
  if (!form.clientName.trim()) {
    ElMessage.warning('请填写客户端名称。')
    return
  }
  creating.value = true
  try {
    const result = await adminApi.createClient(selectedAppId.value, {
      clientName: form.clientName.trim(),
      kind: form.kind,
      redirectUris: splitValues(form.redirectUris),
      scopes: form.scopes,
    })
    form.clientName = ''
    form.redirectUris = ''
    form.scopes = ['openid', 'profile']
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

function openScopes(client: AdminClient) {
  editing.value = client
  editScopes.value = [...client.scopes]
}

async function saveScopes() {
  if (!editing.value || !selectedAppId.value) {
    return
  }
  savingEdit.value = true
  try {
    await adminApi.updateClient(selectedAppId.value, editing.value.clientId, {
      scopes: editScopes.value,
    })
    editing.value = null
    ElMessage.success('权限已更新；授权已按新 scope 重新生效。')
    await loadClients()
  } catch (err) {
    ElMessage.error(err instanceof ApiError ? err.message : '更新权限失败。')
  } finally {
    savingEdit.value = false
  }
}

async function toggle(client: AdminClient) {
  try {
    await adminApi.updateClient(selectedAppId.value, client.clientId, {
      enabled: !client.enabled,
    })
    await loadClients()
  } catch (err) {
    ElMessage.error(err instanceof ApiError ? err.message : '操作失败。')
  }
}

watch(selectedAppId, () => {
  if (!identityScoped.value) {
    form.scopes = form.scopes.filter((scope) => scope !== 'app_roles')
  }
  void loadClients()
})

onMounted(async () => {
  try {
    const [catalog] = await Promise.all([scopesApi.list(), loadApps()])
    scopeCatalog.value = catalog
    await loadClients()
  } catch (err) {
    ElMessage.error(err instanceof ApiError ? err.message : '客户端配置加载失败。')
  }
})
</script>

<template>
  <section>
    <h1 class="admin-page-title">OAuth 客户端</h1>
    <p class="form-sub">Scopes 使用受控多选；可选项由后端权限目录提供，不允许自由输入。</p>

    <el-form inline class="admin-toolbar">
      <el-form-item label="应用">
        <el-select v-model="selectedAppId" filterable style="width: 300px">
          <el-option
            v-for="app in apps"
            :key="app.id"
            :label="`${app.name}（${app.id}）`"
            :value="app.id"
          />
        </el-select>
      </el-form-item>
      <el-form-item label="身份范围">
        <el-tag :type="identityScoped ? 'warning' : 'info'">
          {{ identityScoped ? (selectedApp?.identityScopeAppId || '指定应用') : '全部 ShyID 用户' }}
        </el-tag>
      </el-form-item>
    </el-form>

    <el-form inline class="admin-toolbar" @submit.prevent="create">
      <el-form-item label="名称" required>
        <el-input v-model="form.clientName" maxlength="200" style="width: 170px" />
      </el-form-item>
      <el-form-item label="类型">
        <el-select v-model="form.kind" style="width: 150px">
          <el-option label="WEB（BFF）" value="WEB" />
          <el-option label="PUBLIC（SPA）" value="PUBLIC" />
        </el-select>
      </el-form-item>
      <el-form-item label="回调地址">
        <el-input
          v-model="form.redirectUris"
          placeholder="多个地址用逗号或换行分隔"
          style="width: 240px"
        />
      </el-form-item>
      <el-form-item label="应用权限">
        <el-select
          v-model="form.scopes"
          multiple
          filterable
          collapse-tags
          collapse-tags-tooltip
          placeholder="请选择权限"
          style="width: 230px"
        >
          <el-option
            v-for="scope in scopeCatalog"
            :key="scope.code"
            :label="`${scope.label} · ${scope.code}`"
            :value="scope.code"
            :disabled="scopeDisabled(scope)"
          >
            <span>{{ scope.label }}</span>
            <span class="mono muted" style="margin-left: 8px">{{ scope.code }}</span>
          </el-option>
        </el-select>
      </el-form-item>
      <el-form-item>
        <el-button type="primary" native-type="submit" :disabled="!selectedAppId" :loading="creating">
          创建客户端
        </el-button>
      </el-form-item>
    </el-form>

    <el-table v-loading="loading" :data="clients" empty-text="这个应用还没有客户端。">
      <el-table-column label="client_id" min-width="180">
        <template #default="{ row }"><span class="mono">{{ row.clientId }}</span></template>
      </el-table-column>
      <el-table-column prop="clientName" label="名称" min-width="130" />
      <el-table-column prop="kind" label="类型" width="90" />
      <el-table-column label="已授予权限" min-width="210">
        <template #default="{ row }">
          <el-tag
            v-for="scope in row.scopes"
            :key="scope"
            size="small"
            effect="plain"
            style="margin: 2px"
          >
            {{ scope }}
          </el-tag>
        </template>
      </el-table-column>
      <el-table-column label="状态" width="100">
        <template #default="{ row }">
          <el-tag size="small" :type="row.enabled ? 'success' : 'danger'">
            {{ row.enabled ? '已启用' : '已停用' }}
          </el-tag>
        </template>
      </el-table-column>
      <el-table-column label="操作" width="170" fixed="right">
        <template #default="{ row }">
          <el-button size="small" @click="openScopes(row as AdminClient)">编辑权限</el-button>
          <el-button size="small" @click="toggle(row as AdminClient)">
            {{ row.enabled ? '停用' : '启用' }}
          </el-button>
        </template>
      </el-table-column>
    </el-table>

    <el-dialog
      :model-value="!!editing"
      title="编辑应用权限"
      width="540px"
      @update:model-value="editing = null"
    >
      <p class="form-sub">修改 scope 会撤销该客户端现有授权，用户下次访问时重新确认。</p>
      <el-select
        v-model="editScopes"
        multiple
        filterable
        style="width: 100%"
        placeholder="请选择权限"
      >
        <el-option
          v-for="scope in scopeCatalog"
          :key="scope.code"
          :label="`${scope.label} · ${scope.code}`"
          :value="scope.code"
          :disabled="scopeDisabled(scope)"
        >
          <div>
            <strong>{{ scope.label }}</strong>
            <span class="mono muted" style="margin-left: 8px">{{ scope.code }}</span>
            <div class="muted small">{{ scope.description }}</div>
          </div>
        </el-option>
      </el-select>
      <template #footer>
        <el-button @click="editing = null">取消</el-button>
        <el-button type="primary" :loading="savingEdit" @click="saveScopes">保存权限</el-button>
      </template>
    </el-dialog>
  </section>
</template>
