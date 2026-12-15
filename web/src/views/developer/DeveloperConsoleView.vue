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
  Role,
} from '@/api/types'
import { useAuthStore } from '@/stores/auth'

const auth = useAuthStore()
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
})
const clientForm = reactive({
  clientName: '',
  kind: 'WEB' as 'WEB' | 'PUBLIC',
  redirectUris: '',
  scopes: ['openid', 'profile:nickname', 'profile:avatar'],
})
const editingClient = ref<AdminClient | null>(null)
const editScopes = ref<string[]>([])
const memberForm = reactive({ userId: '', roles: ['USER'] as Role[] })
const editingMember = ref<AdminMember | null>(null)
const memberRoles = ref<Role[]>([])

const selectedApp = computed(() => apps.value.find((app) => app.id === selectedAppId.value))
const roleOptions = computed<Role[]>(() =>
  auth.user?.role === 'OWNER'
    ? ['USER', 'DEVELOPER', 'ADMIN', 'OWNER']
    : ['USER', 'DEVELOPER', 'ADMIN'],
)

function splitValues(value: string): string[] {
  return value.split(/[\s,，\n]+/).map((item) => item.trim()).filter(Boolean)
}

function scopeDisabled(scope: OAuthScopeDefinition): boolean {
  return scope.required
}

function openCreateApp() {
  editingAppId.value = ''
  Object.assign(appForm, {
    id: '',
    name: '',
    description: '',
    homepageUrl: '',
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
    clientForm.scopes = ['openid', 'profile:nickname', 'profile:avatar']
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
  if (!memberForm.userId.trim() || memberForm.roles.length === 0) {
    ElMessage.warning('请填写用户 ID 并选择至少一个身份。')
    return
  }
  saving.value = true
  try {
    await developerApi.addMember(selectedAppId.value, {
      userId: memberForm.userId.trim(),
      roles: memberForm.roles,
    })
    memberForm.userId = ''
    memberForm.roles = ['USER']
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

function openMemberRoles(member: AdminMember): void {
  editingMember.value = member
  memberRoles.value = [...member.roles]
}

function closeMemberRoles(): void {
  editingMember.value = null
  memberRoles.value = []
}

async function saveMemberRoles(): Promise<void> {
  if (!editingMember.value || memberRoles.value.length === 0) return
  saving.value = true
  try {
    await developerApi.updateMember(selectedAppId.value, editingMember.value.userId, {
      roles: memberRoles.value,
    })
    closeMemberRoles()
    await loadDetail()
  } catch (err) {
    ElMessage.error(err instanceof ApiError ? err.message : '身份更新失败。')
  } finally {
    saving.value = false
  }
}

async function removeMember(member: AdminMember) {
  try {
    await ElMessageBox.confirm(`移除成员 ${member.username}？`, '移除成员', {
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
        <p class="form-sub">自助添加业务系统，管理 OAuth 客户端和应用成员。</p>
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
          <span class="small">成员授权制</span>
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
            <el-tag type="info">仅当前应用成员</el-tag>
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
              <el-form-item label="应用身份">
                <el-select v-model="memberForm.roles" multiple style="width: 220px">
                  <el-option v-for="role in roleOptions" :key="role" :label="role" :value="role" />
                </el-select>
              </el-form-item>
              <el-form-item>
                <el-button type="primary" native-type="submit" :loading="saving">添加成员</el-button>
              </el-form-item>
            </el-form>
            <el-table :data="members" empty-text="还没有成员。">
              <el-table-column label="用户" min-width="150">
                <template #default="{ row }">
                  <span class="mono">@{{ row.username }}</span>
                </template>
              </el-table-column>
              <el-table-column label="ShyID ID" min-width="200">
                <template #default="{ row }">
                  <span class="mono muted">{{ row.userId }}</span>
                </template>
              </el-table-column>
              <el-table-column label="应用身份" min-width="160">
                <template #default="{ row }">
                  <el-tag
                    v-for="role in row.roles"
                    :key="role"
                    size="small"
                    effect="plain"
                    style="margin: 2px"
                  >{{ role }}</el-tag>
                </template>
              </el-table-column>
              <el-table-column label="状态" width="100">
                <template #default="{ row }">{{ row.status }}</template>
              </el-table-column>
              <el-table-column label="操作" width="210">
                <template #default="{ row }">
                  <el-button size="small" @click="openMemberRoles(row as AdminMember)">身份</el-button>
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

    <el-dialog
      :model-value="!!editingMember"
      title="修改应用身份"
      width="440px"
      @update:model-value="closeMemberRoles"
    >
      <el-select v-model="memberRoles" multiple style="width: 100%">
        <el-option v-for="role in roleOptions" :key="role" :label="role" :value="role" />
      </el-select>
      <template #footer>
        <el-button @click="closeMemberRoles">取消</el-button>
        <el-button type="primary" :loading="saving" :disabled="memberRoles.length === 0" @click="saveMemberRoles">保存身份</el-button>
      </template>
    </el-dialog>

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
