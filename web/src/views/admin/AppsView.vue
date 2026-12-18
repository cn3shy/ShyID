<script setup lang="ts">
import { computed, onMounted, reactive, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import PageHeader from '@/components/PageHeader.vue'
import AppWorkspaceShell from '@/components/apps/AppWorkspaceShell.vue'
import JoinRequestsPanel from '@/components/apps/JoinRequestsPanel.vue'
import { adminApi } from '@/api/admin'
import { membersApi } from '@/api/members'
import { scopesApi } from '@/api/scopes'
import { ApiError } from '@/api/http'
import type {
  AdminApp,
  AdminClient,
  AdminMember,
  AdminUser,
  OAuthScopeDefinition,
  Role,
} from '@/api/types'

type AdminTab = 'clients' | 'members' | 'requests'

const route = useRoute()
const router = useRouter()

const apps = ref<AdminApp[]>([])
const clients = ref<AdminClient[]>([])
const members = ref<AdminMember[]>([])
const scopeCatalog = ref<OAuthScopeDefinition[]>([])
const selectedAppId = ref('')
const activeTab = ref<AdminTab>(readRouteTab())
const pendingCount = ref(0)
const loading = ref(false)
const ready = ref(false)
let syncingQuery = false

const appDrawer = ref(false)
const editingAppId = ref('')
const appForm = reactive({
  id: '',
  name: '',
  description: '',
  logoUrl: '',
  homepageUrl: '',
  status: 'ACTIVE' as 'ACTIVE' | 'DISABLED',
  openLogin: true,
})

const clientDialog = ref(false)
const clientForm = reactive({
  clientName: '',
  kind: 'WEB' as 'WEB' | 'PUBLIC',
  redirectUris: '',
  scopes: ['openid', 'profile:nickname', 'profile:avatar'],
  postLogoutRedirectUris: '',
  backchannelLogoutUri: '',
  deviceFlowEnabled: false,
  requireMfa: false,
})
const editingClient = ref<AdminClient | null>(null)
const editScopes = ref<string[]>([])
const saving = ref(false)

const memberDialog = ref(false)
const memberResults = ref<AdminUser[]>([])
const memberSearching = ref(false)
const memberSaving = ref(false)
const memberForm = reactive({ userId: '' })

const ownerDialog = ref(false)
const ownerQuery = ref('')
const ownerResults = ref<AdminUser[]>([])
const ownerSearching = ref(false)
const ownerSaving = ref(false)
const ownerForm = reactive({ userId: '' })

const joinPanel = ref<InstanceType<typeof JoinRequestsPanel> | null>(null)
const selectedApp = computed(() => apps.value.find((app) => app.id === selectedAppId.value))

function readRouteTab(): AdminTab {
  const value = typeof route.query.tab === 'string' ? route.query.tab : ''
  return value === 'members' || value === 'requests' ? value : 'clients'
}

function visibleTab(tab: AdminTab): AdminTab {
  return selectedApp.value?.openLogin && tab !== 'clients' ? 'clients' : tab
}

function normalizeActiveTab(): void {
  activeTab.value = visibleTab(activeTab.value)
}

function splitValues(value: string): string[] {
  return value.split(/[\s,，\n]+/).map((item) => item.trim()).filter(Boolean)
}

function scopeDisabled(scope: OAuthScopeDefinition): boolean {
  return scope.required
}

function loginRuleLabel(openLogin: boolean): string {
  return openLogin ? '所有 ShyID' : '成员授权制'
}

function ownerName(app: AdminApp): string {
  if (!app.ownerUserId) return '系统'
  return app.ownerDisplayName || app.ownerUsername || app.ownerUserId
}

function canOwnApp(user: AdminUser): boolean {
  return user.status === 'ACTIVE'
    && ['DEVELOPER', 'ADMIN', 'OWNER'].includes(user.role)
}

function syncQuery() {
  normalizeActiveTab()
  if (!ready.value || !selectedAppId.value) return
  const routeAppId = typeof route.query.appId === 'string' ? route.query.appId : ''
  if (routeAppId === selectedAppId.value && route.query.tab === activeTab.value) return
  syncingQuery = true
  void router.replace({
    query: {
      ...route.query,
      appId: selectedAppId.value,
      tab: activeTab.value,
    },
  }).finally(() => {
    syncingQuery = false
  })
}

function openCreateApp() {
  editingAppId.value = ''
  Object.assign(appForm, {
    id: '',
    name: '',
    description: '',
    logoUrl: '',
    homepageUrl: '',
    status: 'ACTIVE',
    openLogin: true,
  })
  appDrawer.value = true
}

function openEditApp(app: AdminApp) {
  editingAppId.value = app.id
  Object.assign(appForm, {
    id: app.id,
    name: app.name,
    description: app.description ?? '',
    logoUrl: app.logoUrl ?? '',
    homepageUrl: app.homepageUrl ?? '',
    status: app.status,
    openLogin: app.openLogin,
  })
  appDrawer.value = true
}

async function loadApps() {
  apps.value = await adminApi.apps()
  if (!apps.value.some((app) => app.id === selectedAppId.value)) {
    selectedAppId.value = apps.value[0]?.id ?? ''
  }
}

async function loadMembers() {
  if (!selectedAppId.value) {
    members.value = []
    return
  }
  members.value = await membersApi.list(selectedAppId.value)
}

async function loadDetail() {
  if (!selectedAppId.value) {
    clients.value = []
    members.value = []
    pendingCount.value = 0
    return
  }
  loading.value = true
  try {
    ;[clients.value, members.value] = await Promise.all([
      adminApi.clients(selectedAppId.value),
      membersApi.list(selectedAppId.value),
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
  const common = {
    name: appForm.name.trim(),
    description: appForm.description.trim() || null,
    logoUrl: appForm.logoUrl.trim(),
    homepageUrl: appForm.homepageUrl.trim() || null,
    openLogin: appForm.openLogin,
  }
  try {
    const saved = editingAppId.value
      ? await adminApi.updateApp(editingAppId.value, { ...common, status: appForm.status })
      : await adminApi.createApp({ id: appForm.id.trim() || undefined, ...common })
    selectedAppId.value = saved.id
    appDrawer.value = false
    ElMessage.success(editingAppId.value ? '应用已更新。' : '应用已创建。')
    await loadApps()
    await loadDetail()
    joinPanel.value?.reload()
  } catch (err) {
    ElMessage.error(err instanceof ApiError ? err.message : '保存应用失败。')
  } finally {
    saving.value = false
  }
}

async function toggleApp(app: AdminApp) {
  const next = app.status === 'ACTIVE' ? 'DISABLED' : 'ACTIVE'
  if (next === 'DISABLED') {
    try {
      await ElMessageBox.confirm(`停用「${app.name}」？`, '停用应用', { type: 'warning' })
    } catch {
      return
    }
  }
  try {
    await adminApi.updateApp(app.id, { status: next })
    await loadApps()
  } catch (err) {
    ElMessage.error(err instanceof ApiError ? err.message : '操作失败。')
  }
}

function openCreateClient() {
  Object.assign(clientForm, {
    clientName: '',
    kind: 'WEB',
    redirectUris: '',
    scopes: ['openid', 'profile:nickname', 'profile:avatar'],
    postLogoutRedirectUris: '',
    backchannelLogoutUri: '',
    deviceFlowEnabled: false,
    requireMfa: false,
  })
  clientDialog.value = true
}

async function createClient() {
  if (!selectedAppId.value || !clientForm.clientName.trim()) {
    ElMessage.warning('请填写客户端名称。')
    return
  }
  saving.value = true
  try {
    const result = await adminApi.createClient(selectedAppId.value, {
      clientName: clientForm.clientName.trim(),
      kind: clientForm.kind,
      redirectUris: splitValues(clientForm.redirectUris),
      scopes: clientForm.scopes,
      postLogoutRedirectUris: splitValues(clientForm.postLogoutRedirectUris),
      backchannelLogoutUri: clientForm.backchannelLogoutUri.trim() || null,
      deviceFlowEnabled: clientForm.deviceFlowEnabled,
      requireMfa: clientForm.requireMfa,
    })
    clientDialog.value = false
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
  if (!editingClient.value) return
  saving.value = true
  try {
    await adminApi.updateClient(selectedAppId.value, editingClient.value.clientId, {
      scopes: editScopes.value,
    })
    editingClient.value = null
    ElMessage.success('权限已更新；授权已按新 scope 重新生效。')
    await loadDetail()
  } catch (err) {
    ElMessage.error(err instanceof ApiError ? err.message : '更新权限失败。')
  } finally {
    saving.value = false
  }
}

async function rotateSecret(client: AdminClient) {
  try {
    const result = await adminApi.rotateClientSecret(selectedAppId.value, client.clientId)
    await ElMessageBox.alert(result.clientSecret, '新 client secret（只显示一次）', {
      confirmButtonText: '我已保存',
    })
    await loadDetail()
  } catch (err) {
    ElMessage.error(err instanceof ApiError ? err.message : '轮换失败。')
  }
}

async function showDiagnostics(client: AdminClient) {
  try {
    const result = await adminApi.clientDiagnostics(selectedAppId.value, client.clientId)
    await ElMessageBox.alert(result.checks.join('\n'), result.healthy ? '接入检查通过' : '接入检查发现问题')
  } catch (err) {
    ElMessage.error(err instanceof ApiError ? err.message : '诊断失败。')
  }
}

async function archiveClient(client: AdminClient) {
  try {
    await ElMessageBox.confirm(`归档「${client.clientName}」并撤销现有授权？`, '归档客户端', {
      type: 'warning',
    })
    await adminApi.archiveClient(selectedAppId.value, client.clientId)
    await loadDetail()
  } catch {
    // cancelled
  }
}

async function toggleClient(client: AdminClient) {
  try {
    await adminApi.updateClient(selectedAppId.value, client.clientId, {
      enabled: !client.enabled,
    })
    await loadDetail()
  } catch (err) {
    ElMessage.error(err instanceof ApiError ? err.message : '操作失败。')
  }
}

async function searchMemberUsers(query = '') {
  memberSearching.value = true
  try {
    const result = await adminApi.users(query.trim(), 1, 30)
    memberResults.value = result.items.filter((user) => user.status !== 'DELETED')
  } catch (err) {
    ElMessage.error(err instanceof ApiError ? err.message : '用户搜索失败。')
  } finally {
    memberSearching.value = false
  }
}

function openMemberDialog() {
  memberForm.userId = ''
  memberResults.value = []
  memberDialog.value = true
  void searchMemberUsers('')
}

async function addMember() {
  if (!selectedAppId.value || !memberForm.userId) {
    ElMessage.warning('请选择要添加的 Shy友。')
    return
  }
  memberSaving.value = true
  try {
    await membersApi.add(selectedAppId.value, { userId: memberForm.userId })
    memberDialog.value = false
    ElMessage.success('成员已添加。')
    await loadMembers()
    await joinPanel.value?.reload()
  } catch (err) {
    ElMessage.error(err instanceof ApiError ? err.message : '添加成员失败。')
  } finally {
    memberSaving.value = false
  }
}

async function toggleMember(member: AdminMember) {
  try {
    await membersApi.update(selectedAppId.value, member.userId, {
      status: member.status === 'ACTIVE' ? 'DISABLED' : 'ACTIVE',
    })
    await loadMembers()
  } catch (err) {
    ElMessage.error(err instanceof ApiError ? err.message : '操作失败。')
  }
}

async function removeMember(member: AdminMember) {
  try {
    await ElMessageBox.confirm(
      `从当前应用移除「${member.username}」？移除后将撤销该应用的登录授权。`,
      '移除成员',
      { type: 'warning' },
    )
  } catch {
    return
  }
  try {
    await membersApi.remove(selectedAppId.value, member.userId)
    await loadMembers()
  } catch (err) {
    ElMessage.error(err instanceof ApiError ? err.message : '移除失败。')
  }
}

async function searchOwners(query = ownerQuery.value) {
  ownerSearching.value = true
  try {
    const result = await adminApi.users(query.trim(), 1, 50)
    ownerResults.value = result.items.filter((user) =>
      canOwnApp(user) && user.id !== selectedApp.value?.ownerUserId,
    )
  } catch (err) {
    ElMessage.error(err instanceof ApiError ? err.message : '用户搜索失败。')
  } finally {
    ownerSearching.value = false
  }
}

function openOwnerDialog() {
  ownerForm.userId = ''
  ownerQuery.value = ''
  ownerResults.value = []
  ownerDialog.value = true
  void searchOwners('')
}

async function changeOwner() {
  if (!selectedApp.value || !ownerForm.userId) {
    ElMessage.warning('请选择新的归属用户。')
    return
  }
  const target = ownerResults.value.find((user) => user.id === ownerForm.userId)
  const targetName = target
    ? `${target.displayName}（@${target.username}）`
    : ownerForm.userId
  const memberWarning = selectedApp.value.openLogin
    ? ''
    : ' 当前应用是成员授权制，新归属人若不是有效成员，仍需加入成员后才能登录。'
  try {
    await ElMessageBox.confirm(
      `将「${selectedApp.value.name}」的归属从「${ownerName(selectedApp.value)}」变更为「${targetName}」？`
        + `原归属开发者将失去“我的应用”管理权，新归属人获得管理权。${memberWarning}`,
      '更改应用归属',
      { type: 'warning', confirmButtonText: '确认更改' },
    )
  } catch {
    return
  }

  ownerSaving.value = true
  try {
    await adminApi.changeAppOwner(selectedApp.value.id, ownerForm.userId)
    ownerDialog.value = false
    ElMessage.success('应用归属已更新。')
    await loadApps()
  } catch (err) {
    ElMessage.error(err instanceof ApiError ? err.message : '更改归属失败。')
  } finally {
    ownerSaving.value = false
  }
}

watch(selectedAppId, () => {
  pendingCount.value = 0
  syncQuery()
  void loadDetail()
})

watch(
  () => selectedApp.value?.openLogin,
  (openLogin) => {
    if (!openLogin) return
    pendingCount.value = 0
    normalizeActiveTab()
    syncQuery()
  },
)

watch(activeTab, syncQuery)

watch(
  () => [route.query.appId, route.query.tab],
  ([appIdValue, tabValue]) => {
    if (syncingQuery || !ready.value) return
    const appId = typeof appIdValue === 'string' ? appIdValue : ''
    if (appId && apps.value.some((app) => app.id === appId) && appId !== selectedAppId.value) {
      selectedAppId.value = appId
    }
    const requestedTab = tabValue === 'members' || tabValue === 'requests' ? tabValue : 'clients'
    const tab = visibleTab(requestedTab)
    if (tab !== activeTab.value) {
      activeTab.value = tab
    }
    if (tab !== requestedTab) {
      syncQuery()
    }
  },
)

onMounted(async () => {
  try {
    scopeCatalog.value = await scopesApi.list()
    const requestedAppId = typeof route.query.appId === 'string' ? route.query.appId : ''
    apps.value = await adminApi.apps()
    selectedAppId.value = apps.value.find((app) => app.id === requestedAppId)?.id
      ?? apps.value[0]?.id
      ?? ''
    normalizeActiveTab()
    ready.value = true
    syncQuery()
    await loadDetail()
  } catch (err) {
    ElMessage.error(err instanceof ApiError ? err.message : '应用工作台加载失败。')
  }
})
</script>

<template>
  <section>
    <PageHeader title="应用" description="集中管理业务应用、OAuth 客户端、成员和待审批申请。">
      <template #actions>
        <el-button type="primary" @click="openCreateApp">新建应用</el-button>
      </template>
    </PageHeader>

    <AppWorkspaceShell v-model:selected-app-id="selectedAppId" :apps="apps">
      <template #item-meta="{ app }">
        <el-tag size="small" :type="app.openLogin ? 'success' : 'info'" effect="plain">
          {{ loginRuleLabel(app.openLogin) }}
        </el-tag>
        <el-tag v-if="app.status === 'DISABLED'" size="small" type="danger">已停用</el-tag>
        <span class="muted">归属：{{ ownerName(app) }}</span>
      </template>

      <template v-if="selectedApp">
        <div class="page-card app-summary">
          <div class="app-summary-main">
            <div>
              <h2>{{ selectedApp.name }}</h2>
              <p class="muted small">{{ selectedApp.description || '暂无简介' }}</p>
              <p class="muted small">
                所属用户：{{ ownerName(selectedApp) }}
                <span v-if="selectedApp.ownerUsername" class="mono"> @{{ selectedApp.ownerUsername }}</span>
              </p>
            </div>
          </div>
          <div class="app-summary-actions">
            <el-tag :type="selectedApp.openLogin ? 'success' : 'info'">
              {{ loginRuleLabel(selectedApp.openLogin) }}
            </el-tag>
            <el-tag :type="selectedApp.status === 'ACTIVE' ? 'success' : 'danger'">
              {{ selectedApp.status === 'ACTIVE' ? '已启用' : '已停用' }}
            </el-tag>
            <el-button size="small" @click="openEditApp(selectedApp)">编辑应用</el-button>
            <el-button size="small" @click="openOwnerDialog">更改归属</el-button>
            <el-button
              size="small"
              :type="selectedApp.status === 'ACTIVE' ? 'warning' : 'success'"
              @click="toggleApp(selectedApp)"
            >
              {{ selectedApp.status === 'ACTIVE' ? '停用' : '启用' }}
            </el-button>
          </div>
        </div>

        <div class="page-card app-tabs-card">
          <el-tabs v-model="activeTab">
            <el-tab-pane label="OAuth 客户端" name="clients">
              <div class="tab-toolbar">
                <p class="tab-description">
                  Scopes 使用受控多选；修改 scope 会撤销该客户端现有授权。
                </p>
                <el-button type="primary" size="small" @click="openCreateClient">
                  创建客户端
                </el-button>
              </div>
              <el-table v-loading="loading" :data="clients" empty-text="这个应用还没有客户端。">
                <el-table-column label="client_id" min-width="180">
                  <template #default="{ row }">
                    <span class="mono">{{ row.clientId }}</span>
                  </template>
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
                <el-table-column label="配置" min-width="200">
                  <template #default="{ row }">
                    <el-tag v-if="row.deviceFlowEnabled" size="small">Device Grant</el-tag>
                    <el-tag v-if="row.requireMfa" size="small" type="warning">强制 MFA</el-tag>
                    <el-tag v-if="row.secretRotationPending" size="small" type="danger">旧 Secret 宽限中</el-tag>
                  </template>
                </el-table-column>
                <el-table-column label="操作" width="170" fixed="right">
                  <template #default="{ row }">
                    <el-button size="small" @click="openScopes(row as AdminClient)">
                      编辑权限
                    </el-button>
                    <el-button size="small" @click="toggleClient(row as AdminClient)">
                      {{ row.enabled ? '停用' : '启用' }}
                    </el-button>
                    <el-button size="small" @click="showDiagnostics(row as AdminClient)">诊断</el-button>
                    <el-button v-if="(row as AdminClient).kind === 'WEB'" size="small" @click="rotateSecret(row as AdminClient)">
                      轮换 Secret
                    </el-button>
                    <el-button size="small" type="danger" plain @click="archiveClient(row as AdminClient)">
                      归档
                    </el-button>
                  </template>
                </el-table-column>
              </el-table>
            </el-tab-pane>

            <el-tab-pane v-if="!selectedApp.openLogin" label="应用成员" name="members">
              <div class="tab-toolbar">
                <p class="tab-description">
                  仅允许状态正常的成员登录；也可以由用户主动申请后审批加入。
                </p>
                <el-button type="primary" size="small" @click="openMemberDialog">
                  添加成员
                </el-button>
              </div>
              <el-table v-loading="loading" :data="members" empty-text="当前应用还没有成员。">
                <el-table-column label="成员" min-width="170">
                  <template #default="{ row }">
                    <span class="mono">@{{ row.username }}</span>
                  </template>
                </el-table-column>
                <el-table-column label="ShyID ID" min-width="220">
                  <template #default="{ row }">
                    <span class="mono muted">{{ row.userId }}</span>
                  </template>
                </el-table-column>
                <el-table-column label="状态" width="110">
                  <template #default="{ row }">
                    <el-tag size="small" :type="row.status === 'ACTIVE' ? 'success' : 'danger'">
                      {{ row.status === 'ACTIVE' ? '允许登录' : '已禁用' }}
                    </el-tag>
                  </template>
                </el-table-column>
                <el-table-column label="操作" width="180" fixed="right">
                  <template #default="{ row }">
                    <el-button size="small" @click="toggleMember(row as AdminMember)">
                      {{ row.status === 'ACTIVE' ? '禁用' : '启用' }}
                    </el-button>
                    <el-button
                      size="small"
                      type="danger"
                      plain
                      @click="removeMember(row as AdminMember)"
                    >
                      移除
                    </el-button>
                  </template>
                </el-table-column>
              </el-table>
            </el-tab-pane>

            <el-tab-pane
              v-if="!selectedApp.openLogin"
              :label="`待审批${pendingCount ? ` (${pendingCount})` : ''}`"
              name="requests"
            >
              <JoinRequestsPanel
                ref="joinPanel"
                mode="admin"
                :app-id="selectedAppId"
                @count="pendingCount = $event"
                @approved="loadMembers"
              />
            </el-tab-pane>
          </el-tabs>
        </div>
      </template>
    </AppWorkspaceShell>

    <el-drawer
      v-model="appDrawer"
      :title="editingAppId ? '编辑应用' : '新建应用'"
      size="600px"
    >
      <el-form label-width="130px">
        <el-form-item label="应用 ID">
          <el-input v-model="appForm.id" :disabled="!!editingAppId" placeholder="留空自动生成" maxlength="32" />
        </el-form-item>
        <el-form-item label="名称" required>
          <el-input v-model="appForm.name" maxlength="64" />
        </el-form-item>
        <el-form-item label="应用 Logo URL">
          <el-input
            v-model="appForm.logoUrl"
            placeholder="https://"
            maxlength="512"
          />
        </el-form-item>
        <el-form-item label="简介">
          <el-input v-model="appForm.description" type="textarea" maxlength="512" />
        </el-form-item>
        <el-form-item label="主页">
          <el-input v-model="appForm.homepageUrl" placeholder="https://" maxlength="512" />
        </el-form-item>
        <el-form-item label="ShyID 登录权限">
          <el-radio-group v-model="appForm.openLogin" class="login-rule-options">
            <el-radio :value="true">所有 ShyID</el-radio>
            <el-radio :value="false">不允许（成员授权制）</el-radio>
          </el-radio-group>
          <p class="field-hint">
            {{
              appForm.openLogin
                ? '所有状态正常的 ShyID 用户均可登录，被显式禁用的成员除外。'
                : '仅应用成员可登录；非成员会被引导主动申请加入。'
            }}
          </p>
        </el-form-item>
        <el-form-item v-if="editingAppId" label="状态">
          <el-select v-model="appForm.status" style="width: 180px">
            <el-option label="启用" value="ACTIVE" />
            <el-option label="停用" value="DISABLED" />
          </el-select>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="appDrawer = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="saveApp">保存</el-button>
      </template>
    </el-drawer>

    <el-dialog v-model="clientDialog" title="创建 OAuth 客户端" width="580px">
      <el-form label-width="110px">
        <el-form-item label="名称" required>
          <el-input v-model="clientForm.clientName" maxlength="200" />
        </el-form-item>
        <el-form-item label="类型">
          <el-select v-model="clientForm.kind" style="width: 100%">
            <el-option label="WEB（BFF）" value="WEB" />
            <el-option label="PUBLIC（公开客户端）" value="PUBLIC" />
          </el-select>
        </el-form-item>
        <el-form-item label="回调地址">
          <el-input
            v-model="clientForm.redirectUris"
            type="textarea"
            :rows="2"
            placeholder="每行一个，也可用逗号分隔"
          />
        </el-form-item>
        <el-form-item label="应用权限">
          <el-select
            v-model="clientForm.scopes"
            multiple
            filterable
            collapse-tags
            style="width: 100%"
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
        <el-form-item label="登出回跳地址">
          <el-input v-model="clientForm.postLogoutRedirectUris" type="textarea" :rows="2" placeholder="可选，每行一个" />
        </el-form-item>
        <el-form-item label="Back-Channel Logout">
          <el-input v-model="clientForm.backchannelLogoutUri" placeholder="https://" />
        </el-form-item>
        <el-form-item label="设备授权">
          <el-switch v-model="clientForm.deviceFlowEnabled" />
        </el-form-item>
        <el-form-item label="强制 MFA">
          <el-switch v-model="clientForm.requireMfa" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="clientDialog = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="createClient">创建客户端</el-button>
      </template>
    </el-dialog>

    <el-dialog
      :model-value="!!editingClient"
      title="编辑应用权限"
      width="540px"
      @update:model-value="editingClient = null"
    >
      <p class="form-sub">修改 scope 会撤销该客户端现有授权，用户下次访问时重新确认。</p>
      <el-select v-model="editScopes" multiple filterable style="width: 100%">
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
        <el-button @click="editingClient = null">取消</el-button>
        <el-button type="primary" :loading="saving" @click="saveScopes">保存权限</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="memberDialog" title="添加应用成员" width="520px">
      <el-form label-position="top">
        <el-form-item label="用户">
          <el-select
            v-model="memberForm.userId"
            filterable
            remote
            remote-show-suffix
            :remote-method="searchMemberUsers"
            :loading="memberSearching"
            clearable
            placeholder="输入用户名 / 显示名 / 邮箱搜索"
            style="width: 100%"
          >
            <el-option
              v-for="user in memberResults"
              :key="user.id"
              :label="`${user.displayName}（@${user.username}）· ${user.role}`"
              :value="user.id"
              :disabled="user.status !== 'ACTIVE'"
            />
          </el-select>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="memberDialog = false">取消</el-button>
        <el-button type="primary" :loading="memberSaving" @click="addMember">添加成员</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="ownerDialog" title="更改应用归属" width="540px">
      <el-alert
        type="warning"
        :closable="false"
        show-icon
        title="归属变更只改变应用管理权，不改变客户端、成员和已有授权。"
        class="owner-alert"
      />
      <el-form label-position="top">
        <el-form-item label="当前归属人">
          <strong>{{ selectedApp ? ownerName(selectedApp) : '—' }}</strong>
        </el-form-item>
        <el-form-item label="新归属人">
          <el-select
            v-model="ownerForm.userId"
            filterable
            remote-show-suffix
            :remote-method="searchOwners"
            :loading="ownerSearching"
            placeholder="搜索正常状态的开发者或管理员"
            style="width: 100%"
          >
            <el-option
              v-for="user in ownerResults"
              :key="user.id"
              :label="`${user.displayName}（@${user.username}）· ${user.role}`"
              :value="user.id"
            />
          </el-select>
          <p class="field-hint">
            仅可选择状态正常的 DEVELOPER、ADMIN 或 OWNER；用户搜索只在管理员端提供。
          </p>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="ownerDialog = false">取消</el-button>
        <el-button type="primary" :loading="ownerSaving" @click="changeOwner">
          更改归属
        </el-button>
      </template>
    </el-dialog>
  </section>
</template>

<style scoped>
.app-summary {
  display: flex;
  justify-content: space-between;
  gap: 18px;
  align-items: center;
  margin-bottom: var(--space-4);
}

.app-summary-main {
  min-width: 0;
}

.app-summary h2 {
  margin: 0 0 4px;
}

.app-summary p {
  margin: 0 0 3px;
}

.app-summary-actions {
  display: flex;
  flex-wrap: wrap;
  justify-content: flex-end;
  gap: 8px;
  align-items: center;
}

.app-tabs-card {
  padding-top: 8px;
}

.tab-toolbar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 14px;
  margin-bottom: 12px;
}

.tab-description {
  margin: 0;
  color: var(--color-silt);
  font-size: 13px;
}

.login-rule-options {
  display: flex;
  flex-wrap: wrap;
  gap: 8px 18px;
}

.field-hint {
  width: 100%;
  margin: 6px 0 0;
  color: var(--color-silt);
  font-size: 12px;
  line-height: 1.5;
}

.owner-alert {
  margin-bottom: 14px;
}

@media (max-width: 900px) {
  .app-summary {
    flex-direction: column;
    align-items: flex-start;
  }

  .app-summary-actions {
    justify-content: flex-start;
  }

  .tab-toolbar {
    align-items: flex-start;
    flex-direction: column;
  }
}
</style>
