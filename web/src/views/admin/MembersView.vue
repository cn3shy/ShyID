<script setup lang="ts">
import { onMounted, reactive, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { adminApi } from '@/api/admin'
import { membersApi } from '@/api/members'
import { ApiError } from '@/api/http'
import type { AdminApp, AdminMember, AdminUser } from '@/api/types'

const route = useRoute()
const router = useRouter()

const apps = ref<AdminApp[]>([])
const selectedAppId = ref('')
const members = ref<AdminMember[]>([])
const loading = ref(false)

const addForm = reactive({ userId: '', role: 'member' })
const adding = ref(false)

// user search for the picker
const userQuery = ref('')
const userResults = ref<AdminUser[]>([])
const userSearching = ref(false)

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
  if (!selectedAppId.value || !addForm.userId.trim() || !addForm.role.trim()) {
    ElMessage.warning('选择用户并填写角色。')
    return
  }
  adding.value = true
  try {
    await membersApi.add(selectedAppId.value, {
      userId: addForm.userId.trim(),
      role: addForm.role.trim(),
    })
    ElMessage.success('成员已添加。')
    addForm.userId = ''
    await loadMembers()
  } catch (err) {
    ElMessage.error(err instanceof ApiError ? err.message : '添加成员失败。')
  } finally {
    adding.value = false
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

async function changeRole(member: AdminMember) {
  try {
    const { value } = await ElMessageBox.prompt('输入新的角色（字母、数字、_ 或 -）', '修改角色', {
      inputValue: member.role,
      inputPattern: /^[a-zA-Z0-9_-]{1,32}$/,
      inputErrorMessage: '角色格式不正确',
    })
    await membersApi.update(selectedAppId.value, member.userId, { role: value.trim() })
    await loadMembers()
  } catch {
    // cancelled or failed validation
  }
}

async function remove(member: AdminMember) {
  try {
    await ElMessageBox.confirm(
      `从当前应用身份范围中移除「${member.displayName || member.username}」？`,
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
    <h1 class="admin-page-title">成员</h1>
    <p class="form-sub">管理目标应用身份范围内的用户与单一应用角色。</p>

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
      <el-form-item label="用户 ID">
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
      <el-form-item label="应用角色">
        <el-select
          v-model="addForm.role"
          filterable
          allow-create
          default-first-option
          style="width: 150px"
        >
          <el-option label="member" value="member" />
          <el-option label="manager" value="manager" />
        </el-select>
      </el-form-item>
      <el-form-item>
        <el-button type="primary" :loading="adding" @click="add">添加成员</el-button>
      </el-form-item>
    </el-form>

    <el-table
      v-loading="loading"
      :data="members"
      empty-text="这个应用身份范围还没有成员。"
    >
      <el-table-column label="成员" min-width="180">
        <template #default="{ row }">
          {{ row.displayName }}
          <span class="mono muted" style="margin-left: 6px">@{{ row.username }}</span>
        </template>
      </el-table-column>
      <el-table-column label="角色" width="130">
        <template #default="{ row }">
          <el-tag size="small" effect="plain">{{ row.role }}</el-tag>
        </template>
      </el-table-column>
      <el-table-column label="状态" width="110">
        <template #default="{ row }">
          <el-tag size="small" :type="row.status === 'ACTIVE' ? 'success' : 'danger'">
            {{ row.status }}
          </el-tag>
        </template>
      </el-table-column>
      <el-table-column label="操作" width="200" fixed="right">
        <template #default="{ row }">
          <el-button size="small" @click="changeRole(row as AdminMember)">改角色</el-button>
          <el-button size="small" @click="toggle(row as AdminMember)">
            {{ row.status === 'ACTIVE' ? '停用' : '启用' }}
          </el-button>
          <el-button size="small" type="danger" plain @click="remove(row as AdminMember)">
            移除
          </el-button>
        </template>
      </el-table-column>
    </el-table>
  </section>
</template>
