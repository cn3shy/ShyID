<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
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
const roleOptions = computed<Role[]>(() =>
  auth.user?.role === 'OWNER'
    ? ['USER', 'DEVELOPER', 'ADMIN']
    : ['USER', 'DEVELOPER'],
)

function formatDate(value: string | null): string {
  if (!value) {
    return '—'
  }
  return new Intl.DateTimeFormat('zh-CN', { dateStyle: 'short', timeStyle: 'short' }).format(
    new Date(value),
  )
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

async function changeRole(user: AdminUser, role: Role) {
  try {
    await adminApi.updateUser(user.id, { role })
    ElMessage.success(`「${user.username}」已调整为 ${role}`)
    await load()
  } catch (err) {
    ElMessage.error(err instanceof ApiError ? err.message : '调整角色失败。')
    await load()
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
    <div class="page-head">
      <div>
        <h1 class="admin-page-title">Shy友（用户）</h1>
        <p class="form-sub">搜索用户、查看角色与状态、生成一次性临时密码。</p>
      </div>
    </div>

    <el-form class="admin-toolbar search-form" @submit.prevent="search">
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
            <span class="mono">{{ row.username }}</span>
          </template>
        </el-table-column>
        <el-table-column prop="displayName" label="显示名" min-width="120" />
        <el-table-column label="平台角色" width="150">
          <template #default="{ row }">
            <el-select
              :model-value="row.role"
              size="small"
              :disabled="row.role === 'OWNER' || (row.role === 'ADMIN' && auth.user?.role !== 'OWNER')"
              @change="(role: Role) => changeRole(row as AdminUser, role)"
            >
              <el-option v-for="role in roleOptions" :key="role" :label="role" :value="role" />
            </el-select>
          </template>
        </el-table-column>
        <el-table-column label="状态" width="110">
          <template #default="{ row }">
            <el-tag size="small" :type="row.status === 'ACTIVE' ? 'success' : 'danger'">
              {{ row.status }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="最后登录" min-width="140">
          <template #default="{ row }">{{ formatDate(row.lastLoginAt) }}</template>
        </el-table-column>
        <el-table-column label="操作" width="190" fixed="right">
          <template #default="{ row }">
            <el-button size="small" @click="toggleStatus(row as AdminUser)">
              {{ row.status === 'ACTIVE' ? '禁用' : '启用' }}
            </el-button>
            <el-button size="small" @click="resetPassword(row as AdminUser)">临时密码</el-button>
          </template>
        </el-table-column>
      </el-table>
    </div>

    <el-pagination
      v-model:current-page="page"
      class="admin-pager"
      layout="total, prev, pager, next"
      :page-size="pageSize"
      :total="total"
      @current-change="load"
    />
  </section>
</template>

<style scoped>
.search-form :deep(.el-form-item) {
  width: min(420px, 100%);
  margin-right: 0;
}

.search-form :deep(.el-input),
.search-form :deep(.el-select) {
  width: 100%;
}

.admin-toolbar {
  margin-bottom: var(--space-4);
}

@media (max-width: 720px) {
  .page-head {
    flex-direction: column;
    align-items: stretch;
  }
}
</style>
