<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import PageHeader from '@/components/PageHeader.vue'
import { adminApi } from '@/api/admin'
import { ApiError } from '@/api/http'
import type { AdminUser, Role } from '@/api/types'
import { useAuthStore } from '@/stores/auth'

const auth = useAuthStore()

const users = ref<AdminUser[]>([])
const total = ref(0)
const page = ref(1)
const pageSize = 20
const query = ref('')
const loading = ref(false)
const editing = ref<AdminUser | null>(null)
const editSaving = ref(false)
const editUploading = ref(false)
const selectedFile = ref<File | null>(null)
const fileInput = ref<HTMLInputElement | null>(null)
const editForm = reactive({
  displayName: '',
  email: '',
  bio: '',
  role: 'USER' as Role,
})

const roleOptions = computed<Role[]>(() =>
  auth.user?.role === 'OWNER'
    ? ['USER', 'DEVELOPER', 'ADMIN']
    : ['USER', 'DEVELOPER'],
)
const editRoleOptions = computed<Role[]>(() => {
  const currentRole = editing.value?.role
  if (currentRole && !roleOptions.value.includes(currentRole)) {
    return [currentRole, ...roleOptions.value]
  }
  return roleOptions.value
})
const roleEditable = computed(() =>
  !!editing.value
  && editing.value.role !== 'OWNER'
  && !(editing.value.role === 'ADMIN' && auth.user?.role !== 'OWNER'),
)

function formatDate(value: string | null): string {
  if (!value) return '—'
  return new Intl.DateTimeFormat('zh-CN', { dateStyle: 'short', timeStyle: 'short' }).format(
    new Date(value),
  )
}

function roleLabel(role: Role): string {
  switch (role) {
    case 'OWNER':
      return '站长'
    case 'ADMIN':
      return '管理员'
    case 'DEVELOPER':
      return '开发者'
    default:
      return 'Shy友'
  }
}

async function load() {
  loading.value = true
  try {
    const result = await adminApi.users(query.value, page.value, pageSize)
    users.value = result.items
    total.value = result.total
  } catch (err) {
    ElMessage.error(err instanceof ApiError ? err.message : '用户列表加载失败。')
  } finally {
    loading.value = false
  }
}

function openEdit(user: AdminUser): void {
  editing.value = user
  selectedFile.value = null
  editForm.displayName = user.displayName
  editForm.email = user.email ?? ''
  editForm.bio = user.bio ?? ''
  editForm.role = user.role
}

function closeEdit(): void {
  editing.value = null
  selectedFile.value = null
}

function chooseFile(): void {
  fileInput.value?.click()
}

function onFileChange(event: Event): void {
  const input = event.target as HTMLInputElement
  selectedFile.value = input.files?.[0] ?? null
}

async function saveEdit(): Promise<void> {
  if (!editing.value || editSaving.value) return
  const userId = editing.value.id
  editSaving.value = true
  try {
    await adminApi.updateUser(userId, {
      displayName: editForm.displayName,
      email: editForm.email || null,
      bio: editForm.bio || null,
      ...(roleEditable.value && editForm.role !== editing.value.role
        ? { role: editForm.role }
        : {}),
    })
    if (selectedFile.value) {
      await adminApi.uploadUserAvatar(userId, selectedFile.value)
    }
    ElMessage.success('资料已更新。')
    closeEdit()
    await load()
  } catch (err) {
    ElMessage.error(err instanceof ApiError ? err.message : '资料更新失败。')
  } finally {
    editSaving.value = false
  }
}

async function toggleStatus(user: AdminUser) {
  const next = user.status === 'ACTIVE' ? 'DISABLED' : 'ACTIVE'
  if (next === 'DISABLED') {
    try {
      await ElMessageBox.confirm(`禁用「${user.username}」并撤销其所有会话？`, '禁用用户', {
        type: 'warning',
      })
    } catch {
      return
    }
  }
  try {
    await adminApi.updateUser(user.id, { status: next })
    await load()
  } catch (err) {
    ElMessage.error(err instanceof ApiError ? err.message : '操作失败。')
  }
}

async function resetPassword(user: AdminUser) {
  try {
    await ElMessageBox.confirm(`为「${user.username}」生成一次性临时密码？`, '生成临时密码')
  } catch {
    return
  }
  try {
    const result = await adminApi.resetPassword(user.id)
    await ElMessageBox.alert(result.temporaryPassword, '临时密码只显示一次', {
      confirmButtonText: '我已保存',
    })
    await load()
  } catch (err) {
    ElMessage.error(err instanceof ApiError ? err.message : '操作失败。')
  }
}

function search() {
  page.value = 1
  void load()
}

onMounted(load)
</script>

<template>
  <section>
    <PageHeader title="Shy友（用户）" description="维护 ShyID 身份资料、状态和全局角色。" />

    <el-form class="workspace-toolbar search-form" @submit.prevent="search">
      <el-form-item label="搜索">
        <el-input
          v-model="query"
          style="width: 240px"
          placeholder="用户名 / 显示名 / 邮箱"
          clearable
        />
      </el-form-item>
      <el-form-item>
        <el-button type="primary" native-type="submit">搜索</el-button>
      </el-form-item>
    </el-form>

    <div class="table-wrap">
      <el-table
        v-loading="loading"
        :data="users"
        empty-text="还没有 Shy友。创建邀请码，邀请第一个 Shy友。"
      >
        <el-table-column label="用户名" min-width="130">
          <template #default="{ row }">
            <div class="user-cell">
              <img v-if="row.avatarUrl" class="cell-avatar" :src="row.avatarUrl" alt="" />
              <span v-else class="cell-avatar cell-avatar--empty">
                {{ row.displayName.slice(0, 1) }}
              </span>
              <span class="mono">{{ row.username }}</span>
            </div>
          </template>
        </el-table-column>
        <el-table-column prop="displayName" label="显示名" min-width="120" />
        <el-table-column prop="email" label="邮箱" min-width="180" />
        <el-table-column label="全局角色" width="110">
          <template #default="{ row }">
            <el-tag size="small" effect="plain">{{ roleLabel(row.role) }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="状态" width="95">
          <template #default="{ row }">
            <el-tag size="small" :type="row.status === 'ACTIVE' ? 'success' : 'danger'">
              {{ row.status === 'ACTIVE' ? '正常' : '禁用' }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="最近登录" width="150">
          <template #default="{ row }">{{ formatDate(row.lastLoginAt) }}</template>
        </el-table-column>
        <el-table-column label="操作" width="270" fixed="right">
          <template #default="{ row }">
            <div class="row-actions">
              <el-button size="small" @click="openEdit(row as AdminUser)">编辑资料</el-button>
              <el-button size="small" @click="resetPassword(row as AdminUser)">重置密码</el-button>
              <el-button
                size="small"
                :type="row.status === 'ACTIVE' ? 'warning' : 'success'"
                :disabled="row.role === 'OWNER'"
                @click="toggleStatus(row as AdminUser)"
              >
                {{ row.status === 'ACTIVE' ? '禁用' : '启用' }}
              </el-button>
            </div>
          </template>
        </el-table-column>
      </el-table>
    </div>

    <el-drawer
      :model-value="!!editing"
      :title="editing ? `编辑 ${editing.displayName}` : '编辑资料'"
      size="600px"
      @update:model-value="closeEdit"
    >
      <el-form v-if="editing" label-position="top" @submit.prevent="saveEdit">
        <div class="edit-avatar-row">
          <img v-if="editing.avatarUrl" class="edit-avatar" :src="editing.avatarUrl" alt="" />
          <span v-else class="edit-avatar edit-avatar--empty">
            {{ editing.displayName.slice(0, 1) }}
          </span>
          <div>
            <el-button size="small" @click="chooseFile">选择头像</el-button>
            <p class="file-name">{{ selectedFile?.name ?? 'JPG / PNG / WebP，最大 2MB' }}</p>
          </div>
          <input
            ref="fileInput"
            class="hidden-file"
            type="file"
            accept="image/jpeg,image/png,image/webp"
            @change="onFileChange"
          />
        </div>

        <el-form-item label="显示名">
          <el-input v-model="editForm.displayName" maxlength="32" />
        </el-form-item>
        <el-form-item label="邮箱">
          <el-input v-model="editForm.email" type="email" maxlength="255" />
        </el-form-item>
        <el-form-item label="简介">
          <el-input v-model="editForm.bio" type="textarea" :rows="3" maxlength="280" />
        </el-form-item>
        <el-form-item label="全局角色">
          <el-select v-model="editForm.role" :disabled="!roleEditable" style="width: 100%">
            <el-option v-for="role in editRoleOptions" :key="role" :label="role" :value="role" />
          </el-select>
          <p v-if="editing.role === 'OWNER'" class="field-hint">
            OWNER 身份受保护，不能在此调整。
          </p>
          <p v-else-if="!roleEditable" class="field-hint">
            只有 OWNER 可以调整 ADMIN 身份。
          </p>
        </el-form-item>

        <div class="drawer-actions">
          <el-button @click="closeEdit">取消</el-button>
          <el-button type="primary" :loading="editSaving" @click="saveEdit">保存资料</el-button>
        </div>
      </el-form>
    </el-drawer>
  </section>
</template>

<style scoped>
.row-actions {
  display: flex;
  align-items: center;
  flex-wrap: nowrap;
  gap: 8px;
  white-space: nowrap;
}
.row-actions :deep(.el-button + .el-button) { margin-left: 0; }
.user-cell { display: flex; align-items: center; gap: 8px; min-width: 0; }
.cell-avatar,
.edit-avatar {
  width: 34px; height: 34px;
  border-radius: 50%;
  object-fit: cover;
  border: 1px solid var(--color-line);
  flex: none;
}
.cell-avatar--empty,
.edit-avatar--empty {
  display: grid; place-items: center;
  background: rgba(217, 85, 126, .12);
  color: var(--color-rose);
  font-size: 13px;
}
.edit-avatar { width: 58px; height: 58px; font-size: 22px; }
.edit-avatar-row {
  display: flex; align-items: center; gap: 16px;
  padding: 14px; margin-bottom: 16px;
  border: 1px solid var(--color-line); border-radius: 12px;
}
.file-name { margin: 5px 0 0; font-size: 12px; color: var(--color-silt); }
.field-hint { width: 100%; margin: 6px 0 0; color: var(--color-silt); font-size: 12px; line-height: 1.5; }
.hidden-file { display: none; }
.drawer-actions { display: flex; justify-content: flex-end; gap: 8px; margin-top: 12px; }
</style>
