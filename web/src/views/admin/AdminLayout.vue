<script setup lang="ts">
import { useRoute, useRouter } from 'vue-router'
import { useAuthStore } from '@/stores/auth'

const auth = useAuthStore()
const router = useRouter()
const route = useRoute()

const menuItems = [
  { path: '/admin/dashboard', label: '概览' },
  { path: '/admin/users', label: 'Shy友（用户）' },
  { path: '/admin/points', label: '光点（积分）' },
  { path: '/admin/vip', label: 'Shine 会员' },
  { path: '/admin/orders', label: '订单' },
  { path: '/admin/cards', label: '卡密' },
  { path: '/admin/apps', label: 'Shy港（应用）' },
  { path: '/admin/members', label: '成员' },
  { path: '/admin/clients', label: '客户端' },
  { path: '/admin/webhooks', label: 'Webhook' },
  { path: '/admin/invites', label: '邀请码' },
  { path: '/admin/audit', label: '审计' },
  { path: '/admin/settings', label: '设置' },
]

async function logout() {
  await auth.logout()
  await router.push('/login')
}
</script>

<template>
  <div class="admin-shell">
    <aside class="admin-sidebar">
      <RouterLink to="/admin/dashboard" class="brand-mark">ShyID 管理台</RouterLink>
      <el-menu
        class="admin-menu"
        router
        :default-active="route.path"
        aria-label="管理台导航"
      >
        <el-menu-item v-for="item in menuItems" :key="item.path" :index="item.path">
          {{ item.label }}
        </el-menu-item>
      </el-menu>
      <div class="admin-sidebar-foot">
        <RouterLink to="/me" class="small">返回我的 ShyID</RouterLink>
        <el-button size="small" @click="logout">退出</el-button>
      </div>
    </aside>
    <main class="admin-main">
      <RouterView />
    </main>
  </div>
</template>

<style scoped>
.admin-shell {
  display: grid;
  grid-template-columns: 208px minmax(0, 1fr);
  min-height: 100vh;
  background: var(--color-mist);
}

.admin-sidebar {
  display: flex;
  flex-direction: column;
  gap: var(--space-5);
  padding: var(--space-5) var(--space-3);
  border-right: 1px solid var(--color-line);
  background: var(--color-surface);
}

.admin-menu {
  border-right: none;
  --el-menu-bg-color: transparent;
  --el-menu-text-color: var(--color-silt);
  --el-menu-hover-text-color: var(--color-ink);
  --el-menu-hover-bg-color: rgba(217, 85, 126, 0.07);
  --el-menu-active-color: var(--color-rose);
  --el-menu-item-height: 38px;
  font-size: 14px;
}

.admin-sidebar-foot {
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  gap: var(--space-2);
  margin-top: auto;
}

.admin-sidebar-foot a {
  color: var(--color-silt);
}

.admin-main {
  min-width: 0;
  padding: var(--space-6) var(--space-7);
}

@media (max-width: 760px) {
  .admin-shell {
    grid-template-columns: 1fr;
  }

  .admin-sidebar {
    border-right: 0;
    border-bottom: 1px solid var(--color-line);
  }

  .admin-menu {
    display: flex;
    flex-wrap: wrap;
  }

  .admin-main {
    padding: var(--space-5) var(--space-4);
  }
}
</style>
