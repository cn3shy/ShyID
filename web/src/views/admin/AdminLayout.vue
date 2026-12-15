<script setup lang="ts">
import { ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { useAuthStore } from '@/stores/auth'

const auth = useAuthStore()
const router = useRouter()
const route = useRoute()
const menuOpen = ref(false)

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
  menuOpen.value = false
  await auth.logout()
  await router.push('/login')
}

watch(() => route.path, () => {
  menuOpen.value = false
})
</script>

<template>
  <div class="admin-shell" :class="{ 'menu-open': menuOpen }">
    <header class="admin-mobile-bar">
      <el-button
        aria-controls="admin-sidebar"
        :aria-expanded="menuOpen"
        @click="menuOpen = !menuOpen"
      >
        {{ menuOpen ? '关闭' : '菜单' }}
      </el-button>
      <RouterLink to="/admin/dashboard" class="brand-mark">ShyID 管理台</RouterLink>
      <el-button @click="logout">退出</el-button>
    </header>
    <button
      v-if="menuOpen"
      class="admin-backdrop"
      aria-label="关闭管理台导航"
      @click="menuOpen = false"
    />
    <aside id="admin-sidebar" class="admin-sidebar">
      <RouterLink to="/admin/dashboard" class="brand-mark">ShyID 管理台</RouterLink>
      <el-menu
        class="admin-menu"
        router
        :default-active="route.path"
        aria-label="管理台导航"
        @select="menuOpen = false"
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
  grid-template-columns: 232px minmax(0, 1fr);
  min-height: 100vh;
  background: var(--color-canvas);
}

.admin-sidebar {
  position: sticky;
  top: 0;
  display: flex;
  flex-direction: column;
  gap: var(--space-5);
  height: 100vh;
  padding: var(--space-5) var(--space-3);
  border-right: 1px solid var(--color-line);
  background: var(--color-surface);
}

.admin-mobile-bar,
.admin-backdrop {
  display: none;
}

.admin-menu {
  border-right: none;
  --el-menu-bg-color: transparent;
  --el-menu-text-color: var(--color-silt);
  --el-menu-hover-text-color: var(--color-ink);
  --el-menu-hover-bg-color: rgba(227, 93, 118, 0.07);
  --el-menu-active-color: var(--color-rose);
  --el-menu-item-height: 44px;
  font-size: 14px;
}

.admin-menu :deep(.el-menu-item) {
  margin-bottom: 2px;
  border-radius: 9px;
}

.admin-menu :deep(.el-menu-item.is-active) {
  background: rgba(227, 93, 118, 0.1);
  font-weight: 600;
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
  width: min(100%, 1440px);
  padding: var(--space-6) var(--space-7);
}

@media (max-width: 900px) {
  .admin-shell {
    display: block;
  }

  .admin-mobile-bar {
    position: sticky;
    top: 0;
    z-index: 40;
    display: flex;
    align-items: center;
    justify-content: space-between;
    gap: var(--space-3);
    min-height: 64px;
    padding: 10px var(--space-4);
    border-bottom: 1px solid var(--color-line);
    background: rgba(255, 253, 251, 0.94);
    backdrop-filter: blur(18px);
  }

  .admin-mobile-bar .brand-mark {
    margin-right: auto;
    font-size: 20px;
  }

  .admin-sidebar {
    position: fixed;
    top: 0;
    bottom: 0;
    left: 0;
    z-index: 60;
    width: min(292px, 86vw);
    height: 100vh;
    height: 100dvh;
    border-right: 1px solid var(--color-line);
    box-shadow: var(--shadow-pop);
    transform: translateX(-105%);
    visibility: hidden;
    transition: transform 0.22s ease, visibility 0.22s ease;
  }

  .menu-open .admin-sidebar {
    transform: translateX(0);
    visibility: visible;
  }

  .admin-backdrop {
    position: fixed;
    inset: 0;
    z-index: 50;
    display: block;
    border: 0;
    background: rgba(25, 20, 23, 0.42);
    backdrop-filter: blur(3px);
  }

  .admin-main {
    width: 100%;
    padding: var(--space-5) var(--space-4) var(--space-7);
  }
}
</style>
