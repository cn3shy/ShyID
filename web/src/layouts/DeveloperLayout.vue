<script setup lang="ts">
import { ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { useAuthStore } from '@/stores/auth'

const auth = useAuthStore()
const router = useRouter()
const route = useRoute()
const menuOpen = ref(false)

async function logout() {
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
      <el-button @click="menuOpen = !menuOpen">{{ menuOpen ? '关闭' : '菜单' }}</el-button>
      <RouterLink to="/developer/apps" class="brand-mark">ShyID 开发者</RouterLink>
      <el-button @click="logout">退出</el-button>
    </header>
    <button
      v-if="menuOpen"
      class="admin-backdrop"
      aria-label="关闭开发者导航"
      @click="menuOpen = false"
    />
    <aside id="developer-sidebar" class="admin-sidebar">
      <RouterLink to="/developer/apps" class="brand-mark">ShyID 开发者</RouterLink>
      <el-menu class="admin-menu" router :default-active="route.path">
        <el-menu-item index="/developer/apps">我的应用</el-menu-item>
        <el-menu-item index="/me" @click="router.push('/me')">返回个人中心</el-menu-item>
      </el-menu>
      <div class="admin-sidebar-foot">
        <span class="muted small">{{ auth.user?.displayName }}</span>
        <span class="mono small">{{ auth.user?.role }}</span>
      </div>
    </aside>
    <main class="admin-main">
      <RouterView />
    </main>
  </div>
</template>
