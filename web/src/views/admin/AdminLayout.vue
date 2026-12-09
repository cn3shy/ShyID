<script setup lang="ts">
import { useRouter } from 'vue-router'
import { useAuthStore } from '@/stores/auth'

const auth = useAuthStore()
const router = useRouter()

async function logout() {
  await auth.logout()
  await router.push('/login')
}
</script>

<template>
  <div class="admin-shell">
    <aside class="admin-sidebar">
      <RouterLink to="/admin/dashboard" class="brand-mark">ShyID 管理台</RouterLink>
      <nav class="admin-nav" aria-label="管理台导航">
        <RouterLink to="/admin/dashboard">概览</RouterLink>
        <RouterLink to="/admin/users">Shy友（用户）</RouterLink>
        <RouterLink to="/admin/apps">Shy港（应用）</RouterLink>
        <RouterLink to="/admin/clients">客户端</RouterLink>
        <RouterLink to="/admin/invites">邀请码</RouterLink>
        <RouterLink to="/admin/audit">审计</RouterLink>
        <RouterLink to="/admin/settings">设置</RouterLink>
      </nav>
      <div class="admin-sidebar-foot">
        <RouterLink to="/me" class="small">返回我的 ShyID</RouterLink>
        <button class="btn btn-quiet" type="button" @click="logout">退出</button>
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
  padding: var(--space-5) var(--space-4);
  border-right: 1px solid var(--color-line);
  background: var(--color-surface);
}

.admin-nav {
  display: flex;
  flex-direction: column;
  gap: 2px;
}

.admin-nav a {
  padding: 7px 10px;
  border-radius: var(--radius-control);
  color: var(--color-silt);
  font-size: 14px;
}

.admin-nav a:hover {
  background: rgba(217, 85, 126, 0.07);
  text-decoration: none;
}

.admin-nav a.router-link-active {
  background: rgba(217, 85, 126, 0.1);
  color: var(--color-ink);
}

.admin-nav a.router-link-active::before {
  content: "";
  display: inline-block;
  width: 6px;
  height: 6px;
  margin-right: 8px;
  border-radius: var(--radius-pill);
  background: var(--color-beacon);
  vertical-align: 1px;
}

.admin-sidebar-foot {
  display: flex;
  flex-direction: column;
  gap: var(--space-2);
  margin-top: auto;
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

  .admin-nav {
    flex-direction: row;
    flex-wrap: wrap;
  }

  .admin-main {
    padding: var(--space-5) var(--space-4);
  }
}
</style>
