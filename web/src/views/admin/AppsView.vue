<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import PageHeader from '@/components/PageHeader.vue'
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
  status: 'ACTIVE' as 'ACTIVE' | 'DISABLED',
  openLogin: true,
})

function openCreate() {
  editingId.value = ''
  Object.assign(form, {
    id: '',
    name: '',
    description: '',
    homepageUrl: '',
    status: 'ACTIVE',
    openLogin: true,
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
    status: app.status,
    openLogin: app.openLogin,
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
  saving.value = true
  const common = {
    name: form.name.trim(),
    description: form.description.trim() || null,
    homepageUrl: form.homepageUrl.trim() || null,
    openLogin: form.openLogin,
  }
  try {
    if (editingId.value) {
      await adminApi.updateApp(editingId.value, { ...common, status: form.status })
      ElMessage.success('应用已更新。')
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

onMounted(load)
</script>

<template>
  <section>
    <PageHeader title="应用" description="注册业务应用、管理 OAuth 客户端与应用成员。">
      <template #actions>
        <el-button type="primary" @click="openCreate">新建应用</el-button>
      </template>
    </PageHeader>

    <div class="table-wrap">
      <el-table v-loading="loading" :data="apps" empty-text="还没有应用。">
        <el-table-column label="应用" min-width="210">
          <template #default="{ row }">
            <strong>{{ row.name }}</strong>
            <span class="mono muted" style="margin-left: 8px">{{ row.id }}</span>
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
    </div>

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
        <el-form-item label="公开登录">
          <el-switch v-model="form.openLogin" active-text="所有 ShyID 用户可登录" />
          <span class="open-login-hint">公开应用无需添加成员，所有用户都能用 ShyID 登录。</span>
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



<style scoped>
.open-login-hint {
  margin-left: 12px;
  font-size: 12px;
  color: var(--color-silt);
}
</style>
