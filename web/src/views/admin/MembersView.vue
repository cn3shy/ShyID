<script setup lang="ts">
import { computed, onMounted, reactive, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { adminApi } from '@/api/admin'
import { membersApi } from '@/api/members'
import { ApiError } from '@/api/http'
import { useAuthStore } from '@/stores/auth'
import type { AdminApp, AdminMember, AdminUser, Role } from '@/api/types'

const auth = useAuthStore()
const route = useRoute()
const router = useRouter()

const apps = ref<AdminApp[]>([])
const selectedAppId = ref('')
const members = ref<AdminMember[]>([])
const loading = ref(false)
const addForm = reactive({ userId: '', roles: ['USER'] as Role[] })
const adding = ref(false)
const editing = ref<AdminMember | null>(null)
const editRoles = ref<Role[]>([])
const editSaving = ref(false)

const userQuery = ref('')
const userResults = ref<AdminUser[]>([])
const userSearching = ref(false)

const roleOptions = computed<Role[]>(() =>
  auth.user?.role === 'OWNER'
    ? ['USER', 'DEVELOPER', 'ADMIN', 'OWNER']
    : ['USER', 'DEVELOPER', 'ADMIN'],
)

async function loadApps() {
  apps.value = await adminApi.apps()
  const fromQuery = typeof route.query.appId === 'string' ? route.query.appId : ''
  selectedAppId.value =
    apps.value.find((app) => app.id === fromQuery)?.id ?? apps.value[0]?.id ?? ''
}

async function loadMembers() {
  if (!selectedAppId.value) {
    members.value = []
    return
  }
  loading.value = true
  try {
    members.value = await membersApi.list(selectedAppId.value)
  } catch (err) {
    ElMessage.error(err instanceof ApiError ? err.message : '成员列表加载失败。')
  } finally {
    loading.value = false
  }
}

async function searchUsers() {
  userSearching.value = true
  try {
    const result = await adminApi.users(userQuery.value.trim(), 1, 10)
    userResults.value = result.items
  } catch (err) {
    ElMessage.error(err instanceof ApiError ? err.message : '用户搜索失败。')
  } finally {
    userSearching.value = false
  }
}

async function add() {
  if (!selectedAppId.value || !addForm.userId.trim() || addForm.roles.length === 0) {
    ElMessage.warning('请选择用户和至少一个身份。')
    return
  }
  adding.value = true
  try {
    await membersApi.add(selectedAppId.value, {
      userId: addForm.userId.trim(),
      roles: addForm.roles.length ? addForm.roles : undefined,
    })
    ElMessage.success('成员已添加。')
    addForm.userId = ''
    addForm.roles = ['USER']
    await loadMembers()
  } catch (err) {
    ElMessage.error(err instanceof ApiError ? err.message : '添加成员失败。')
  } finally {
    adding.value = false
  }
}

function openEdit(member: AdminMember): void {
  editing.value = member
  editRoles.value = [...member.roles]
}

function closeEdit(): void {
  editing.value = null
  editRoles.value = []
}

async function saveRoles(): Promise<void> {
  if (!editing.value || editRoles.value.length === 0) return
  editSaving.value = true
  try {
    await membersApi.update(selectedAppId.value, editing.value.userId, {
      roles: editRoles.value,
    })
    ElMessage.success('身份已更新。')
    closeEdit()
    await loadMembers()
  } catch (err) {
    ElMessage.error(err instanceof ApiError ? err.message : '身份更新失败。')
  } finally {
    editSaving.value = false
  }
}

async function toggle(member: AdminMember) {
  const next = member.status === 'ACTIVE' ? 'DISABLED' : 'ACTIVE'
  try {
    await membersApi.update(selectedAppId.value, member.userId, { status: next })
    await loadMembers()
  } catch (err) {
    ElMessage.error(err instanceof ApiError ? err.message : '操作失败。')
  }
}

async function remove(member: AdminMember) {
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

watch(selectedAppId, () => {
  void loadMembers()
  router.replace({ query: { ...route.query, appId: selectedAppId.value } })
})

onMounted(async () => {
  try {
    await loadApps()
    await loadMembers()
    await searchUsers()
  } catch (err) {
    ElMessage.error(err instanceof ApiError ? err.message : '应用列表加载失败。')
  }
})
</script>

<template>
  <section>
    <h1 class="admin-page-title">应用成员</h1>
    <p class="form-sub">只有成员列表中的用户可以登录应用；公开应用所有用户都可登录。身份可省略，默认 USER，仅 DEVELOPER 会在登录时可选 Admin/User。</p>

    <el-form inline class="admin-toolbar">
      <el-form-item label="应用">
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

    <el-form inline class="admin-toolbar" @submit.prevent="add">
      <el-form-item label="搜索 Shy友">
        <el-input
          v-model="userQuery"
          placeholder="用户名 / 显示名"
          style="width: 180px"
          @keydown.enter.prevent="searchUsers"
        />
      </el-form-item>
      <el-form-item label="用户">
        <el-select
          v-model="addForm.userId"
          filterable
          remote-show-suffix
          :remote-method="searchUsers"
          :loading="userSearching"
          placeholder="搜索后选择"
          style="width: 220px"
        >
          <el-option
            v-for="user in userResults"
            :key="user.id"
            :label="`${user.displayName}（@${user.username}）`"
            :value="user.id"
          />
        </el-select>
      </el-form-item>
      <el-form-item label="应用身份（可选）">
        <el-select v-model="addForm.roles" multiple collapse-tags style="width: 220px" placeholder="默认 USER">
          <el-option v-for="role in roleOptions" :key="role" :label="role" :value="role" />
        </el-select>
      </el-form-item>
      <el-form-item>
        <el-button type="primary" :loading="adding" @click="add">添加成员</el-button>
      </el-form-item>
    </el-form>

    <el-table v-loading="loading" :data="members" empty-text="当前应用还没有成员。">
      <el-table-column label="成员" min-width="170">
        <template #default="{ row }">
          <span class="mono">{{ row.username }}</span>
        </template>
      </el-table-column>
      <el-table-column label="ShyID ID" min-width="220">
        <template #default="{ row }">
          <span class="mono muted">{{ row.userId }}</span>
        </template>
      </el-table-column>
      <el-table-column label="应用身份" min-width="180">
        <template #default="{ row }">
          <el-tag
            v-for="role in row.roles"
            :key="role"
            size="small"
            effect="plain"
            style="margin: 2px"
          >
            {{ role }}
          </el-tag>
        </template>
      </el-table-column>
      <el-table-column label="状态" width="105">
        <template #default="{ row }">
          <el-tag size="small" :type="row.status === 'ACTIVE' ? 'success' : 'danger'">
            {{ row.status === 'ACTIVE' ? '允许登录' : '已禁用' }}
          </el-tag>
        </template>
      </el-table-column>
      <el-table-column label="操作" width="220" fixed="right">
        <template #default="{ row }">
          <el-button size="small" @click="openEdit(row as AdminMember)">身份</el-button>
          <el-button size="small" @click="toggle(row as AdminMember)">
            {{ row.status === 'ACTIVE' ? '禁用' : '启用' }}
          </el-button>
          <el-button size="small" type="danger" plain @click="remove(row as AdminMember)">
            移除
          </el-button>
        </template>
      </el-table-column>
    </el-table>

    <el-dialog
      :model-value="!!editing"
      title="修改应用身份"
      width="440px"
      @update:model-value="closeEdit"
    >
      <el-select v-model="editRoles" multiple style="width: 100%">
        <el-option v-for="role in roleOptions" :key="role" :label="role" :value="role" />
      </el-select>
      <p class="dialog-hint">移除 OWNER 后该用户将失去当前应用 Owner 权限。</p>
      <template #footer>
        <el-button @click="closeEdit">取消</el-button>
        <el-button type="primary" :loading="editSaving" :disabled="editRoles.length === 0" @click="saveRoles">
          保存身份
        </el-button>
      </template>
    </el-dialog>
  </section>
</template>

<style scoped>
.dialog-hint {
  margin: 12px 0 0;
  color: var(--color-silt);
  font-size: 12px;
}
</style>


