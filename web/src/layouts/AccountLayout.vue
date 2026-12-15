<script setup lang="ts">
import { computed, ref } from 'vue'
import { useRouter } from 'vue-router'
import { useAuthStore } from '@/stores/auth'

const auth = useAuthStore()
const router = useRouter()
const user = computed(() => auth.user)
const navOpen = ref(false)

async function logout() {
  await auth.logout()
  navOpen.value = false
  await router.push('/login')
}

function closeNav() {
  navOpen.value = false
}
</script>

<template>
  <div class="account-shell">
    <header class="topbar" :class="{ 'nav-open': navOpen }">
      <RouterLink to="/me" class="brand-mark">ShyID</RouterLink>
      <nav class="topnav" aria-label="账户导航">
        <RouterLink to="/me" @click="closeNav">我的 ShyID</RouterLink>
        <RouterLink to="/points" @click="closeNav">光点罐</RouterLink>
        <RouterLink to="/vip" @click="closeNav">Shine 会员</RouterLink>
        <RouterLink to="/security" @click="closeNav">安全</RouterLink>
        <RouterLink to="/sessions" @click="closeNav">登录设备</RouterLink>
        <RouterLink to="/apps" @click="closeNav">已停靠</RouterLink>
        <RouterLink v-if="auth.isAdmin" to="/admin" @click="closeNav">管理台</RouterLink>
      </nav>
      <div class="topbar-actions">
        <div v-if="user" class="user-chip">
          <span class="user-avatar">
            <img v-if="user.avatarUrl" :src="user.avatarUrl" alt="" />
            <template v-else>{{ user.displayName.slice(0, 1) }}</template>
          </span>
          <span class="user-name">{{ user.displayName }}</span>
        </div>
        <el-button size="small" @click="logout">退出</el-button>
        <el-button
          class="mobile-toggle"
          size="small"
          :type="navOpen ? 'primary' : 'default'"
          @click="navOpen = !navOpen"
        >
          {{ navOpen ? '关闭' : '菜单' }}
        </el-button>
      </div>
    </header>
    <main class="account-content">
      <slot />
    </main>
  </div>
</template>
