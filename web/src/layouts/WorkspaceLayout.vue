<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { workspaceHome, workspaceNavigation } from '@/config/navigation'
import { useAuthStore } from '@/stores/auth'

const auth = useAuthStore()
const route = useRoute()
const router = useRouter()
const drawerOpen = ref(false)
let mobileQuery: MediaQueryList | null = null

const user = computed(() => auth.user)
const homePath = computed(() => workspaceHome(auth.isAdmin, auth.user?.role))
const navigationGroups = computed(() => workspaceNavigation(auth.isAdmin, auth.user?.role))
const roleLabel = computed(() => {
  switch (user.value?.role) {
    case 'OWNER':
      return '站长'
    case 'ADMIN':
      return '管理员'
    case 'DEVELOPER':
      return '开发者'
    default:
      return 'Shy友'
  }
})

function closeDrawer() {
  drawerOpen.value = false
}

function handleKeydown(event: KeyboardEvent) {
  if (event.key === 'Escape') {
    closeDrawer()
  }
}

function handleViewportChange(event: MediaQueryListEvent) {
  if (!event.matches) {
    closeDrawer()
  }
}

async function logout() {
  closeDrawer()
  await auth.logout()
  await router.push('/login')
}

watch(
  () => route.fullPath,
  () => {
    closeDrawer()
  },
)

watch(drawerOpen, (open) => {
  document.body.style.overflow = open ? 'hidden' : ''
})

onMounted(() => {
  window.addEventListener('keydown', handleKeydown)
  mobileQuery = window.matchMedia('(max-width: 900px)')
  mobileQuery.addEventListener('change', handleViewportChange)
})
onBeforeUnmount(() => {
  window.removeEventListener('keydown', handleKeydown)
  mobileQuery?.removeEventListener('change', handleViewportChange)
  document.body.style.overflow = ''
})
</script>

<template>
  <div class="workspace-shell" :class="{ 'drawer-open': drawerOpen }">
    <header class="workspace-mobile-bar">
      <el-button
        aria-controls="workspace-sidebar"
        :aria-expanded="drawerOpen"
        @click="drawerOpen = !drawerOpen"
      >
        {{ drawerOpen ? '关闭' : '菜单' }}
      </el-button>
      <RouterLink :to="homePath" class="brand-mark">ShyID</RouterLink>
      <el-button @click="logout">退出</el-button>
    </header>

    <button
      v-if="drawerOpen"
      type="button"
      class="workspace-backdrop"
      aria-label="关闭导航"
      @click="closeDrawer"
    />

    <aside id="workspace-sidebar" class="workspace-sidebar">
      <div class="workspace-brand">
        <RouterLink :to="homePath" class="brand-mark">ShyID</RouterLink>
        <span>统一身份工作区</span>
      </div>

      <nav class="workspace-nav" aria-label="主导航">
        <section
          v-for="group in navigationGroups"
          :key="group.id"
          class="workspace-nav-group"
          :aria-labelledby="`workspace-nav-${group.id}`"
        >
          <p :id="`workspace-nav-${group.id}`" class="workspace-nav-label">{{ group.label }}</p>
          <RouterLink
            v-for="item in group.items"
            :key="item.path"
            :to="item.path"
            class="workspace-nav-link"
            active-class="is-active"
            @click="closeDrawer"
          >
            <span class="workspace-nav-dot" aria-hidden="true" />
            <span>{{ item.label }}</span>
          </RouterLink>
        </section>
      </nav>

      <div v-if="user" class="workspace-sidebar-foot">
        <div class="workspace-user">
          <span class="workspace-user-avatar">
            <img v-if="user.avatarUrl" :src="user.avatarUrl" alt="" />
            <template v-else>{{ user.displayName.slice(0, 1) }}</template>
          </span>
          <span class="workspace-user-copy">
            <strong>{{ user.displayName }}</strong>
            <span class="workspace-user-role">{{ roleLabel }}</span>
          </span>
        </div>
        <el-button size="small" @click="logout">退出登录</el-button>
      </div>
    </aside>

    <main class="workspace-main">
      <div class="workspace-content">
        <RouterView />
      </div>
    </main>
  </div>
</template>
