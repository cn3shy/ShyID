<script setup lang="ts">
import { computed } from 'vue'
import { useRouter } from 'vue-router'
import { useAuthStore } from '@/stores/auth'

const auth = useAuthStore()
const router = useRouter()
const user = computed(() => auth.user)

async function logout() {
  await auth.logout()
  await router.push('/login')
}
</script>

<template>
  <div class="account-shell">
    <header class="topbar">
      <RouterLink to="/me" class="brand-mark">ShyID</RouterLink>
      <nav class="topnav" aria-label="账户导航">
        <RouterLink to="/me">我的 ShyID</RouterLink>
        <RouterLink to="/points">光点罐</RouterLink>
        <RouterLink to="/vip">Shine 会员</RouterLink>
        <RouterLink to="/security">安全</RouterLink>
        <RouterLink to="/sessions">登录设备</RouterLink>
        <RouterLink to="/apps">已停靠</RouterLink>
        <RouterLink v-if="auth.isAdmin" to="/admin">管理台</RouterLink>
      </nav>
      <span v-if="user" class="muted small">Shy友 · {{ user.displayName }}</span>
      <el-button size="small" @click="logout">退出</el-button>
    </header>
    <main class="account-content">
      <slot />
    </main>
  </div>
</template>
