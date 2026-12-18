<script setup lang="ts">
import { computed, onMounted, reactive, ref, watch } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import PageHeader from '@/components/PageHeader.vue'
import AppWorkspaceShell from '@/components/apps/AppWorkspaceShell.vue'
import JoinRequestsPanel from '@/components/apps/JoinRequestsPanel.vue'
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
const activeTab = ref<'clients' | 'members' | 'requests'>('clients')
const pendingCount = ref(0)
const loading = ref(false)
const saving = ref(false)

const appDrawer = ref(false)
const editingAppId = ref('')
const appForm = reactive({
  id: '',
  name: '',
  description: '',
  logoUrl: '',
  homepageUrl: '',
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
const joinPanel = ref<InstanceType<typeof JoinRequestsPanel> | null>(null)

const selectedApp = computed(() => apps.value.find((app) => app.id === selectedAppId.value))

function splitValues(value: string): string[] {
  return value.split(/[\s,，\n]+/).map((item) => item.trim()).filter(Boolean)
}

function scopeDisabled(scope: OAuthScopeDefinition): boolean {
  return scope.required
}

function loginRuleLabel(openLogin: boolean): string {
  return openLogin ? '所有 ShyID' : '成员授权制'
}

function openCreateApp() {
  editingAppId.value = ''
  Object.assign(appForm, {
    id: '',
    name: '',
    description: '',
    logoUrl: '',
    homepageUrl: '',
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
    openLogin: app.openLogin,
  })
  appDrawer.value = true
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

async function loadApps() {
  apps.value = await developerApi.apps()
  if (!apps.value.some((app) => app.id === selectedAppId.value)) {
    selectedAppId.value = apps.value[0]?.id ?? ''
  }
}

async function loadMembers() {
  if (!selectedAppId.value) {
    members.value = []
    return
  }
  members.value = await developerApi.members(selectedAppId.value)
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
    logoUrl: appForm.logoUrl.trim(),
    homepageUrl: appForm.homepageUrl.trim() || null,
    openLogin: appForm.openLogin,
  }
  try {
    const saved = editingAppId.value
      ? await developerApi.updateApp(editingAppId.value, payload)
      : await developerApi.createApp({ id: appForm.id.trim() || undefined, ...payload })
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

async function rotateSecret(client: AdminClient) {
  try {
    const result = await developerApi.rotateSecret(selectedAppId.value, client.clientId)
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
    const result = await developerApi.diagnostics(selectedAppId.value, client.clientId)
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
    await developerApi.archiveClient(selectedAppId.value, client.clientId)
    await loadDetail()
  } catch {
    // cancelled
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

async function toggleMember(member: AdminMember) {
  try {
    await developerApi.updateMember(selectedAppId.value, member.userId, {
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
      `移除成员「${member.username}」？移除后将撤销该应用的登录授权。`,
      '移除成员',
      { type: 'warning' },
    )
  } catch {
    return
  }
  try {
    await developerApi.removeMember(selectedAppId.value, member.userId)
    await loadMembers()
  } catch (err) {
    ElMessage.error(err instanceof ApiError ? err.message : '移除失败。')
  }
}

watch(selectedAppId, () => {
  pendingCount.value = 0
  void loadDetail()
})

watch(
  () => selectedApp.value?.openLogin,
  (openLogin) => {
    if (openLogin) {
      activeTab.value = 'clients'
      pendingCount.value = 0
    }
  },
  { immediate: true },
)

onMounted(async () => {
  try {
    scopeCatalog.value = await scopesApi.list()
    await loadApps()
    await loadDetail()
  } catch (err) {
    ElMessage.error(err instanceof ApiError ? err.message : '我的应用加载失败。')
  }
})
</script>

<template>
  <section>
    <PageHeader
      title="我的应用"
      description="自助添加业务系统，管理登录范围、OAuth 客户端和申请审批。"
    >
      <template #actions>
        <el-button type="primary" @click="openCreateApp">添加业务应用</el-button>
      </template>
    </PageHeader>

    <AppWorkspaceShell v-model:selected-app-id="selectedAppId" :apps="apps">
      <template #item-meta="{ app }">
        <el-tag size="small" :type="app.openLogin ? 'success' : 'info'" effect="plain">
          {{ loginRuleLabel(app.openLogin) }}
        </el-tag>
        <el-tag v-if="app.status === 'DISABLED'" size="small" type="danger">已停用</el-tag>
      </template>

      <template v-if="selectedApp">
        <div class="page-card app-summary">
          <div>
            <h2>{{ selectedApp.name }}</h2>
            <p class="muted small">{{ selectedApp.description || '暂无简介' }}</p>
          </div>
          <div class="app-summary-actions">
            <el-tag :type="selectedApp.openLogin ? 'success' : 'info'">
              {{ loginRuleLabel(selectedApp.openLogin) }}
            </el-tag>
            <el-button size="small" @click="openEditApp(selectedApp)">编辑应用</el-button>
          </div>
        </div>

        <div class="page-card app-tabs-card">
          <el-tabs v-model="activeTab">
            <el-tab-pane label="OAuth 客户端" name="clients">
              <el-alert
                v-if="selectedApp.openLogin"
                type="success"
                :closable="false"
                show-icon
                title="所有状态正常的 ShyID 用户都可直接登录。"
                class="tab-alert"
              />
              <el-alert
                v-else
                type="info"
                :closable="false"
                show-icon
                title="仅应用成员可登录；非成员会看到“申请加入”，由你审批。"
                class="tab-alert"
              />
              <div class="tab-toolbar">
                <span class="muted small">Scopes 使用受控多选。</span>
                <el-button type="primary" size="small" @click="openCreateClient">
                  创建客户端
                </el-button>
              </div>
              <el-table v-loading="loading" :data="clients" empty-text="还没有客户端。">
                <el-table-column label="client_id" min-width="180">
                  <template #default="{ row }">
                    <span class="mono">{{ row.clientId }}</span>
                  </template>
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
                    >
                      {{ scope }}
                    </el-tag>
                  </template>
                </el-table-column>
                <el-table-column label="状态" width="90">
                  <template #default="{ row }">
                    <el-tag size="small" :type="row.enabled ? 'success' : 'danger'">
                      {{ row.enabled ? '已启用' : '已停用' }}
                    </el-tag>
                  </template>
                </el-table-column>
                <el-table-column label="配置" min-width="180">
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
              <p class="tab-description">
                成员由用户主动申请、你审批后加入。你可以停用或移除已有成员，但不能搜索全部 ShyID 用户。
              </p>
              <el-table v-loading="loading" :data="members" empty-text="还没有成员。">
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
                mode="developer"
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
      :title="editingAppId ? '编辑应用' : '添加业务应用'"
      size="600px"
    >
      <el-form label-width="130px">
        <el-form-item label="应用 ID">
          <el-input v-model="appForm.id" :disabled="!!editingAppId" placeholder="留空自动生成" />
        </el-form-item>
        <el-form-item label="名称" required>
          <el-input v-model="appForm.name" maxlength="64" />
        </el-form-item>
        <el-form-item label="简介">
          <el-input v-model="appForm.description" type="textarea" maxlength="512" />
        </el-form-item>
        <el-form-item label="应用 Logo URL">
          <el-input v-model="appForm.logoUrl" placeholder="https://" maxlength="512" />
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
                ? '所有状态正常的 ShyID 用户均可登录。'
                : '仅应用成员可登录；非成员会被引导主动申请加入。'
            }}
          </p>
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
      width="520px"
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
.app-summary {
  display: flex;
  justify-content: space-between;
  gap: 16px;
  align-items: center;
  margin-bottom: var(--space-4);
}

.app-summary h2 {
  margin: 0 0 4px;
}

.app-summary p {
  margin: 0;
}

.app-summary-actions {
  display: flex;
  gap: 10px;
  align-items: center;
}

.app-tabs-card {
  padding-top: 8px;
}

.tab-toolbar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  margin-bottom: 12px;
}

.tab-description {
  margin: 0 0 14px;
  color: var(--color-silt);
  font-size: 13px;
}

.tab-alert {
  margin-bottom: 12px;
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

@media (max-width: 900px) {
  .app-summary {
    flex-direction: column;
    align-items: flex-start;
  }
}
</style>
