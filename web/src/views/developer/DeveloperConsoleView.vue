<script setup lang="ts">
import { computed, onMounted, reactive, ref, watch } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { developerApi } from '@/api/developer'
import { scopesApi } from '@/api/scopes'
import { ApiError } from '@/api/http'
import type {
  AdminApp,
  AdminClient,
  AdminMember,
  OAuthScopeDefinition,
} from '@/api/types'

const apps = ref<AdminApp[]>([])
const clients = ref<AdminClient[]>([])
const members = ref<AdminMember[]>([])
const scopeCatalog = ref<OAuthScopeDefinition[]>([])
const selectedAppId = ref('')
const loading = ref(false)
const saving = ref(false)
const appDialog = ref(false)
const editingAppId = ref('')
const appForm = reactive({
  id: '',
  name: '',
  description: '',
  homepageUrl: '',
  identityScopeMode: 'ALL' as 'ALL' | 'APP',
  identityScopeAppId: '__self__',
})
const clientForm = reactive({
  clientName: '',
  kind: 'WEB' as 'WEB' | 'PUBLIC',
  redirectUris: '',
  scopes: ['openid', 'profile'],
})
const editingClient = ref<AdminClient | null>(null)
const editScopes = ref<string[]>([])
const memberForm = reactive({ userId: '', role: 'member' })

const selectedApp = computed(() => apps.value.find((app) => app.id === selectedAppId.value))
const identityScoped = computed(() => selectedApp.value?.identityScopeMode === 'APP')
const targetApps = computed(() => apps.value.filter((app) => app.id !== editingAppId.value))

function splitValues(value: string): string[] {
  return value.split(/[\s,，\n]+/).map((item) => item.trim()).filter(Boolean)
}

function scopeDisabled(scope: OAuthScopeDefinition): boolean {
  return scope.required || (scope.requiresIdentityScope && !identityScoped.value)
}

function openCreateApp() {
  editingAppId.value = ''
  Object.assign(appForm, {
    id: '',
    name: '',
    description: '',
    homepageUrl: '',
    identityScopeMode: 'ALL',
    identityScopeAppId: '__self__',
  })
  appDialog.value = true
}

function openEditApp(app: AdminApp) {
  editingAppId.value = app.id
  Object.assign(appForm, {
    id: app.id,
    name: app.name,
    description: app.description ?? '',
    homepageUrl: app.homepageUrl ?? '',
    identityScopeMode: app.identityScopeMode,
    identityScopeAppId:
      app.identityScopeAppId === app.id ? '__self__' : (app.identityScopeAppId ?? '__self__'),
  })
  appDialog.value = true
}

async function loadApps() {
  apps.value = await developerApi.apps()
  if (!apps.value.some((app) => app.id === selectedAppId.value)) {
    selectedAppId.value = apps.value[0]?.id ?? ''
  }
}

async function loadDetail() {
  if (!selectedAppId.value) {
    clients.value = []
    members.value = []
    return
  }
  loading.value = true
  try {
    ;[clients.value, members.value] = await Promise.all([
      developerApi.clients(selectedAppId.value),
      developerApi.members(selectedAppId.value),
    ])
  } catch (err) {
    ElMessage.error(err instanceof ApiError ? err.message : '应用详情加载失败。')
  } finally {
    loading.value = false
  }
}

async function saveApp() {
  if (!appForm.name.trim()) {
    ElMessage.warning('请填写应用名称。')
    return
  }
  saving.value = true
  const payload = {
    name: appForm.name.trim(),
    description: appForm.description.trim() || null,
    homepageUrl: appForm.homepageUrl.trim() || null,
    identityScopeMode: appForm.identityScopeMode,
    identityScopeAppId:
      appForm.identityScopeMode === 'APP' ? appForm.identityScopeAppId : null,
  }
  try {
    const saved = editingAppId.value
      ? await developerApi.updateApp(editingAppId.value, payload)
      : await developerApi.createApp({ id: appForm.id.trim() || undefined, ...payload })
    selectedAppId.value = saved.id
    appDialog.value = false
    ElMessage.success(editingAppId.value ? '应用已更新。' : '应用已创建。')
    await loadApps()
    await loadDetail()
  } catch (err) {
    ElMessage.error(err instanceof ApiError ? err.message : '保存应用失败。')
  } finally {
    saving.value = false
  }
}

async function createClient() {
  if (!selectedAppId.value || !clientForm.clientName.trim()) {
    ElMessage.warning('请填写客户端名称。')
    return
  }
  saving.value = true
  try {
    const result = await developerApi.createClient(selectedAppId.value, {
      clientName: clientForm.clientName.trim(),
      kind: clientForm.kind,
      redirectUris: splitValues(clientForm.redirectUris),
      scopes: clientForm.scopes,
    })
    clientForm.clientName = ''
    clientForm.redirectUris = ''
    clientForm.scopes = ['openid', 'profile']
    await loadDetail()
    if (result.clientSecret) {
      await ElMessageBox.alert(result.clientSecret, 'client secret 只显示一次', {
        confirmButtonText: '我已保存',
      })
    }
  } catch (err) {
    ElMessage.error(err instanceof ApiError ? err.message : '创建客户端失败。')
  } finally {
    saving.value = false
  }
}

function openScopes(client: AdminClient) {
  editingClient.value = client
  editScopes.value = [...client.scopes]
}

async function saveScopes() {
  if (!editingClient.value) {
    return
  }
  saving.value = true
  try {
    await developerApi.updateClient(selectedAppId.value, editingClient.value.clientId, {
      scopes: editScopes.value,
    })
    editingClient.value = null
    ElMessage.success('应用权限已更新。')
    await loadDetail()
  } catch (err) {
    ElMessage.error(err instanceof ApiError ? err.message : '更新权限失败。')
  } finally {
    saving.value = false
  }
}

async function toggleClient(client: AdminClient) {
  try {
    await developerApi.updateClient(selectedAppId.value, client.clientId, {
      enabled: !client.enabled,
    })
    await loadDetail()
  } catch (err) {
    ElMessage.error(err instanceof ApiError ? err.message : '操作失败。')
  }
}

async function addMember() {
  if (!memberForm.userId.trim() || !memberForm.role.trim()) {
    ElMessage.warning('请填写用户 ID 和应用角色。')
    return
  }
  saving.value = true
  try {
    await developerApi.addMember(selectedAppId.value, {
      userId: memberForm.userId.trim(),
      role: memberForm.role.trim(),
    })
    memberForm.userId = ''
    await loadDetail()
  } catch (err) {
    ElMessage.error(err instanceof ApiError ? err.message : '添加成员失败。')
  } finally {
    saving.value = false
  }
}

async function toggleMember(member: AdminMember) {
  try {
    await developerApi.updateMember(selectedAppId.value, member.userId, {
      status: member.status === 'ACTIVE' ? 'DISABLED' : 'ACTIVE',
    })
    await loadDetail()
  } catch (err) {
    ElMessage.error(err instanceof ApiError ? err.message : '操作失败。')
  }
}

async function changeMemberRole(member: AdminMember) {
  try {
    const { value } = await ElMessageBox.prompt('输入应用内角色', '修改角色', {
      inputValue: member.role,
      inputPattern: /^[a-zA-Z0-9_-]{1,32}$/,
      inputErrorMessage: '角色格式不正确',
    })
    await developerApi.updateMember(selectedAppId.value, member.userId, { role: value.trim() })
    await loadDetail()
  } catch {
    // cancelled or request failed above
  }
}

async function removeMember(member: AdminMember) {
  try {
    await ElMessageBox.confirm(`移除成员 ${member.displayName || member.username}？`, '移除成员', {
      type: 'warning',
    })
  } catch {
    return
  }
  try {
    await developerApi.removeMember(selectedAppId.value, member.userId)
    await loadDetail()
  } catch (err) {
    ElMessage.error(err instanceof ApiError ? err.message : '移除失败。')
  }
}

watch(selectedAppId, () => {
  if (!identityScoped.value) {
    clientForm.scopes = clientForm.scopes.filter((scope) => scope !== 'app_roles')
  }
  void loadDetail()
})

onMounted(async () => {
  try {
    scopeCatalog.value = await scopesApi.list()
    await loadApps()
    await loadDetail()
  } catch (err) {
    ElMessage.error(err instanceof ApiError ? err.message : '开发者工作台加载失败。')
  }
})
</script>

<template>
  <section>
    <div class="page-head">
      <div>
        <h1 class="admin-page-title">我的应用</h1>
        <p class="form-sub">自助添加业务系统，配置身份范围、OAuth 客户端和应用成员。</p>
      </div>
      <el-button type="primary" @click="openCreateApp">添加业务应用</el-button>
    </div>

    <div class="developer-layout">
      <aside class="page-card developer-apps">
        <button
          v-for="app in apps"
          :key="app.id"
          class="developer-app-item"
          :class="{ active: app.id === selectedAppId }"
          @click="selectedAppId = app.id"
        >
          <strong>{{ app.name }}</strong>
          <span class="mono small muted">{{ app.id }}</span>
          <span class="small">
            {{ app.identityScopeMode === 'APP'
              ? `身份范围：${app.identityScopeAppId === app.id ? '应用自身' : app.identityScopeAppId}`
              : '身份范围：全部 ShyID 用户' }}
          </span>
        </button>
        <el-empty v-if="!apps.length" description="还没有应用" :image-size="60" />
      </aside>

      <div v-if="selectedApp" class="developer-detail">
        <div class="page-card app-summary">
          <div>
            <h2>{{ selectedApp.name }}</h2>
            <p class="muted small">{{ selectedApp.description || '暂无简介' }}</p>
          </div>
          <div class="app-summary-actions">
            <el-tag :type="identityScoped ? 'warning' : 'info'">
              ShyID 身份范围：{{ identityScoped ? (selectedApp.identityScopeAppId === selectedApp.id ? '应用自身' : selectedApp.identityScopeAppId) : '全部用户' }}
            </el-tag>
            <el-button size="small" @click="openEditApp(selectedApp)">编辑应用</el-button>
          </div>
        </div>

        <el-tabs>
          <el-tab-pane label="OAuth 客户端">
            <el-form inline class="admin-toolbar" @submit.prevent="createClient">
              <el-form-item label="名称" required>
                <el-input v-model="clientForm.clientName" style="width: 150px" />
              </el-form-item>
              <el-form-item label="类型">
                <el-select v-model="clientForm.kind" style="width: 140px">
                  <el-option label="WEB（BFF）" value="WEB" />
                  <el-option label="PUBLIC（SPA）" value="PUBLIC" />
                </el-select>
              </el-form-item>
              <el-form-item label="回调地址">
                <el-input v-model="clientForm.redirectUris" style="width: 210px" placeholder="https://example.com/callback" />
              </el-form-item>
              <el-form-item label="应用权限">
                <el-select
                  v-model="clientForm.scopes"
                  multiple
                  filterable
                  collapse-tags
                  style="width: 220px"
                >
                  <el-option
                    v-for="scope in scopeCatalog"
                    :key="scope.code"
                    :label="`${scope.label} · ${scope.code}`"
                    :value="scope.code"
                    :disabled="scopeDisabled(scope)"
                  />
                </el-select>
              </el-form-item>
              <el-form-item>
                <el-button type="primary" native-type="submit" :loading="saving">创建客户端</el-button>
              </el-form-item>
            </el-form>

            <el-table v-loading="loading" :data="clients" empty-text="还没有客户端。">
              <el-table-column label="client_id" min-width="180">
                <template #default="{ row }"><span class="mono">{{ row.clientId }}</span></template>
              </el-table-column>
              <el-table-column prop="clientName" label="名称" min-width="120" />
              <el-table-column prop="kind" label="类型" width="90" />
              <el-table-column label="Scopes" min-width="220">
                <template #default="{ row }">
                  <el-tag
                    v-for="scope in row.scopes"
                    :key="scope"
                    size="small"
                    effect="plain"
                    style="margin: 2px"
                  >{{ scope }}</el-tag>
                </template>
              </el-table-column>
              <el-table-column label="操作" width="170">
                <template #default="{ row }">
                  <el-button size="small" @click="openScopes(row as AdminClient)">编辑权限</el-button>
                  <el-button size="small" @click="toggleClient(row as AdminClient)">
                    {{ row.enabled ? '停用' : '启用' }}
                  </el-button>
                </template>
              </el-table-column>
            </el-table>
          </el-tab-pane>

          <el-tab-pane label="应用成员">
            <el-form inline class="admin-toolbar" @submit.prevent="addMember">
              <el-form-item label="用户 ID" required>
                <el-input v-model="memberForm.userId" placeholder="精确 ShyID 用户 ID" style="width: 240px" />
              </el-form-item>
              <el-form-item label="应用角色">
                <el-select v-model="memberForm.role" filterable allow-create style="width: 140px">
                  <el-option label="member" value="member" />
                  <el-option label="manager" value="manager" />
                </el-select>
              </el-form-item>
              <el-form-item>
                <el-button type="primary" native-type="submit" :loading="saving">添加成员</el-button>
              </el-form-item>
            </el-form>
            <el-table :data="members" empty-text="还没有成员。">
              <el-table-column label="用户" min-width="180">
                <template #default="{ row }">
                  {{ row.displayName }} <span class="mono muted">@{{ row.username }}</span>
                </template>
              </el-table-column>
              <el-table-column label="应用角色" width="120">
                <template #default="{ row }">
                  <el-tag size="small" effect="plain">{{ row.role }}</el-tag>
                </template>
              </el-table-column>
              <el-table-column label="状态" width="100">
                <template #default="{ row }">{{ row.status }}</template>
              </el-table-column>
              <el-table-column label="操作" width="210">
                <template #default="{ row }">
                  <el-button size="small" @click="changeMemberRole(row as AdminMember)">改角色</el-button>
                  <el-button size="small" @click="toggleMember(row as AdminMember)">
                    {{ row.status === 'ACTIVE' ? '停用' : '启用' }}
                  </el-button>
                  <el-button size="small" type="danger" plain @click="removeMember(row as AdminMember)">移除</el-button>
                </template>
              </el-table-column>
            </el-table>
          </el-tab-pane>
        </el-tabs>
      </div>
    </div>

    <el-dialog v-model="appDialog" :title="editingAppId ? '编辑应用' : '添加业务应用'" width="540px">
      <el-form label-width="130px">
        <el-form-item label="应用 ID">
          <el-input v-model="appForm.id" :disabled="!!editingAppId" placeholder="留空自动生成" />
        </el-form-item>
        <el-form-item label="名称" required>
          <el-input v-model="appForm.name" maxlength="64" />
        </el-form-item>
        <el-form-item label="简介">
          <el-input v-model="appForm.description" type="textarea" />
        </el-form-item>
        <el-form-item label="主页">
          <el-input v-model="appForm.homepageUrl" placeholder="https://" />
        </el-form-item>
        <el-form-item label="ShyID 身份范围">
          <el-radio-group v-model="appForm.identityScopeMode">
            <el-radio value="ALL">全部 ShyID 用户</el-radio>
            <el-radio value="APP">指定目标应用</el-radio>
          </el-radio-group>
        </el-form-item>
        <el-form-item v-if="appForm.identityScopeMode === 'APP'" label="目标应用">
          <el-select v-model="appForm.identityScopeAppId" style="width: 100%">
            <el-option label="当前应用自身" value="__self__" />
            <el-option
              v-for="app in targetApps"
              :key="app.id"
              :label="`${app.name}（${app.id}）`"
              :value="app.id"
            />
          </el-select>
          <span class="field-hint">只能选择自己名下的应用；跨应用由管理员配置。</span>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="appDialog = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="saveApp">保存</el-button>
      </template>
    </el-dialog>

    <el-dialog
      :model-value="!!editingClient"
      title="编辑应用权限"
      width="520px"
      @update:model-value="editingClient = null"
    >
      <el-select v-model="editScopes" multiple filterable style="width: 100%">
        <el-option
          v-for="scope in scopeCatalog"
          :key="scope.code"
          :label="`${scope.label} · ${scope.code}`"
          :value="scope.code"
          :disabled="scopeDisabled(scope)"
        />
      </el-select>
      <template #footer>
        <el-button @click="editingClient = null">取消</el-button>
        <el-button type="primary" :loading="saving" @click="saveScopes">保存权限</el-button>
      </template>
    </el-dialog>
  </section>
</template>

<style scoped>
.developer-layout {
  display: grid;
  grid-template-columns: 260px minmax(0, 1fr);
  gap: var(--space-4);
  align-items: start;
}

.developer-apps {
  display: flex;
  flex-direction: column;
  gap: 8px;
  padding: 12px;
}

.developer-app-item {
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  gap: 4px;
  width: 100%;
  padding: 12px;
  border: 1px solid var(--color-line);
  border-radius: 12px;
  background: transparent;
  cursor: pointer;
  text-align: left;
}

.developer-app-item.active {
  border-color: var(--color-beacon);
  background: rgba(227, 93, 118, 0.08);
}

.developer-detail {
  min-width: 0;
}

.app-summary {
  display: flex;
  justify-content: space-between;
  gap: 16px;
  align-items: center;
  margin-bottom: var(--space-4);
}

.app-summary-actions {
  display: flex;
  gap: 10px;
  align-items: center;
}

@media (max-width: 900px) {
  .developer-layout {
    grid-template-columns: 1fr;
  }

  .app-summary {
    flex-direction: column;
    align-items: flex-start;
  }
}
</style>
