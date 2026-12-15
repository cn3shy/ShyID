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
  { path: '/admin/users', label: '用户' },
  { path: '/admin/apps', label: '应用' },
  { path: '/admin/members', label: '成员' },
  { path: '/admin/clients', label: '客户端' },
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
