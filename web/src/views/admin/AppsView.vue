<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { adminApi } from '@/api/admin'
import { ApiError } from '@/api/http'
import type { AdminApp } from '@/api/types'

const apps = ref<AdminApp[]>([])
const loading = ref(false)
const saving = ref(false)
const dialogOpen = ref(false)
const editingId = ref('')
const form = reactive({
  id: '',
  name: '',
  description: '',
  homepageUrl: '',
  identityScopeMode: 'ALL' as 'ALL' | 'APP',
  identityScopeAppId: '__self__',
  status: 'ACTIVE' as 'ACTIVE' | 'DISABLED',
})

const targetApps = computed(() =>
  apps.value.filter((app) => app.id !== editingId.value),
)

function openCreate() {
  editingId.value = ''
  Object.assign(form, {
    id: '',
    name: '',
    description: '',
    homepageUrl: '',
    identityScopeMode: 'ALL',
    identityScopeAppId: '__self__',
    status: 'ACTIVE',
  })
  dialogOpen.value = true
}

function openEdit(app: AdminApp) {
  editingId.value = app.id
  Object.assign(form, {
    id: app.id,
    name: app.name,
    description: app.description ?? '',
    homepageUrl: app.homepageUrl ?? '',
    identityScopeMode: app.identityScopeMode,
    identityScopeAppId:
      app.identityScopeAppId === app.id ? '__self__' : (app.identityScopeAppId ?? '__self__'),
    status: app.status,
  })
  dialogOpen.value = true
}

async function load() {
  loading.value = true
  try {
    apps.value = await adminApi.apps()
  } catch (err) {
    ElMessage.error(err instanceof ApiError ? err.message : '应用列表加载失败。')
  } finally {
    loading.value = false
  }
}

async function save() {
  if (!form.name.trim()) {
    ElMessage.warning('请填写应用名称。')
    return
  }
  if (form.identityScopeMode === 'APP' && !form.identityScopeAppId) {
    ElMessage.warning('请选择目标身份应用。')
    return
  }
  saving.value = true
  const common = {
    name: form.name.trim(),
    description: form.description.trim() || null,
    homepageUrl: form.homepageUrl.trim() || null,
    identityScopeMode: form.identityScopeMode,
    identityScopeAppId:
      form.identityScopeMode === 'APP' ? form.identityScopeAppId : null,
  }
  try {
    if (editingId.value) {
      await adminApi.updateApp(editingId.value, { ...common, status: form.status })
      ElMessage.success('应用已更新；身份范围变化会撤销旧授权。')
    } else {
      await adminApi.createApp({ id: form.id.trim() || undefined, ...common })
      ElMessage.success('应用已创建。')
    }
    dialogOpen.value = false
    await load()
  } catch (err) {
    ElMessage.error(err instanceof ApiError ? err.message : '保存应用失败。')
  } finally {
    saving.value = false
  }
}

async function toggle(app: AdminApp) {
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
    await load()
  } catch (err) {
    ElMessage.error(err instanceof ApiError ? err.message : '操作失败。')
  }
}

function scopeLabel(app: AdminApp): string {
  if (app.identityScopeMode !== 'APP') {
    return '全部 ShyID 用户'
  }
  return app.identityScopeAppId === app.id
    ? `应用自身（${app.id}）`
    : (app.identityScopeAppId ?? '未设置')
}

onMounted(load)
</script>

<template>
  <section>
    <div class="page-head">
      <div>
        <h1 class="admin-page-title">应用</h1>
        <p class="form-sub">注册业务应用、配置 ShyID 身份范围和 OAuth 客户端。</p>
      </div>
      <el-button type="primary" @click="openCreate">新建应用</el-button>
    </div>

    <el-table v-loading="loading" :data="apps" empty-text="还没有应用。">
      <el-table-column label="应用" min-width="210">
        <template #default="{ row }">
          <strong>{{ row.name }}</strong>
          <span class="mono muted" style="margin-left: 8px">{{ row.id }}</span>
        </template>
      </el-table-column>
      <el-table-column label="ShyID 身份范围" min-width="190">
        <template #default="{ row }">
          <el-tag size="small" :type="row.identityScopeMode === 'APP' ? 'warning' : 'info'">
            {{ scopeLabel(row as AdminApp) }}
          </el-tag>
        </template>
      </el-table-column>
      <el-table-column prop="ownerDisplayName" label="所属用户" width="160">
        <template #default="{ row }">
          <span :title="row.ownerUserId || ''">
            {{ row.ownerDisplayName || row.ownerUsername || '系统' }}
          </span>
        </template>
      </el-table-column>
      <el-table-column label="状态" width="100">
        <template #default="{ row }">
          <el-tag size="small" :type="row.status === 'ACTIVE' ? 'success' : 'danger'">
            {{ row.status }}
          </el-tag>
        </template>
      </el-table-column>
      <el-table-column label="操作" width="280" fixed="right">
        <template #default="{ row }">
          <el-button size="small" @click="openEdit(row as AdminApp)">编辑</el-button>
          <RouterLink :to="{ name: 'admin-clients', query: { appId: row.id } }">
            <el-button size="small">客户端</el-button>
          </RouterLink>
          <RouterLink :to="{ name: 'admin-members', query: { appId: row.id } }">
            <el-button size="small">成员</el-button>
          </RouterLink>
          <el-button size="small" @click="toggle(row as AdminApp)">
            {{ row.status === 'ACTIVE' ? '停用' : '启用' }}
          </el-button>
        </template>
      </el-table-column>
    </el-table>

    <el-dialog v-model="dialogOpen" :title="editingId ? '编辑应用' : '新建应用'" width="560px">
      <el-form label-width="130px">
        <el-form-item label="应用 ID">
          <el-input v-model="form.id" :disabled="!!editingId" placeholder="留空自动生成" maxlength="32" />
        </el-form-item>
        <el-form-item label="名称" required>
          <el-input v-model="form.name" maxlength="64" />
        </el-form-item>
        <el-form-item label="简介">
          <el-input v-model="form.description" type="textarea" maxlength="512" />
        </el-form-item>
        <el-form-item label="主页">
          <el-input v-model="form.homepageUrl" placeholder="https://" maxlength="512" />
        </el-form-item>
        <el-form-item label="ShyID 身份范围">
          <el-radio-group v-model="form.identityScopeMode">
            <el-radio value="ALL">全部 ShyID 用户</el-radio>
            <el-radio value="APP">指定目标应用</el-radio>
          </el-radio-group>
        </el-form-item>
        <el-form-item v-if="form.identityScopeMode === 'APP'" label="目标应用">
          <el-select v-model="form.identityScopeAppId" style="width: 100%">
            <el-option label="当前应用自身" value="__self__" />
            <el-option
              v-for="app in targetApps"
              :key="app.id"
              :label="`${app.name}（${app.id}）`"
              :value="app.id"
            />
          </el-select>
          <span class="field-hint">只有目标应用中状态为 ACTIVE 的成员才能登录/授权。</span>
        </el-form-item>
        <el-form-item v-if="editingId" label="状态">
          <el-select v-model="form.status" style="width: 160px">
            <el-option label="启用" value="ACTIVE" />
            <el-option label="停用" value="DISABLED" />
          </el-select>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="dialogOpen = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="save">保存</el-button>
      </template>
    </el-dialog>
  </section>
</template>
