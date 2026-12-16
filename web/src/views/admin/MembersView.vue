<script setup lang="ts">
import { onMounted, reactive, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import PageHeader from '@/components/PageHeader.vue'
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
const addForm = reactive({ userId: '' })
const adding = ref(false)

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
  if (!selectedAppId.value || !addForm.userId.trim()) {
    ElMessage.warning('请选择要添加的 Shy友。')
    return
  }
  adding.value = true
  try {
    await membersApi.add(selectedAppId.value, { userId: addForm.userId.trim() })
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
    <PageHeader
      title="应用成员"
      description="成员加入即可登录应用（公开应用无需添加，所有用户都能登录）；返回给应用的身份由 ShyID 全局身份决定：Owner/Admin 为 Admin，归属应用的 Developer 登录时可选，其余为 User。"
    />

    <el-form inline class="workspace-toolbar">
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

    <el-form inline class="workspace-toolbar" @submit.prevent="add">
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
      <el-form-item>
        <el-button type="primary" :loading="adding" @click="add">添加成员</el-button>
      </el-form-item>
    </el-form>

    <div class="table-wrap">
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
        <el-table-column label="状态" width="105">
          <template #default="{ row }">
            <el-tag size="small" :type="row.status === 'ACTIVE' ? 'success' : 'danger'">
              {{ row.status === 'ACTIVE' ? '允许登录' : '已禁用' }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="180" fixed="right">
          <template #default="{ row }">
            <el-button size="small" @click="toggle(row as AdminMember)">
              {{ row.status === 'ACTIVE' ? '禁用' : '启用' }}
            </el-button>
            <el-button size="small" type="danger" plain @click="remove(row as AdminMember)">
              移除
            </el-button>
          </template>
        </el-table-column>
      </el-table>
    </div>
  </section>
</template>
