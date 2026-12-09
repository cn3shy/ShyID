<script setup lang="ts">
import { onMounted, ref } from 'vue'
import AccountLayout from '@/layouts/AccountLayout.vue'
import { appsApi } from '@/api/apps'
import { ApiError } from '@/api/http'
import type { MyApp } from '@/api/types'

const apps = ref<MyApp[]>([])
const error = ref('')
const loading = ref(false)

async function load() {
  error.value = ''
  loading.value = true
  try {
    apps.value = await appsApi.listMine()
  } catch (err) {
    error.value = err instanceof ApiError ? err.message : '已停靠的 Shy港加载失败。'
  } finally {
    loading.value = false
  }
}

async function revoke(app: MyApp) {
  if (!window.confirm(`撤销「${app.name}」对你 ShyID 的访问？`)) {
    return
  }
  error.value = ''
  try {
    await appsApi.revoke(app.appId)
    await load()
  } catch (err) {
    error.value = err instanceof ApiError ? err.message : '撤销失败，请稍后再试。'
  }
}

onMounted(load)
</script>

<template>
  <AccountLayout>
    <section class="identity-band">
      <h1>已停靠的 Shy港</h1>
      <p class="form-sub">这些应用可以读取你授权的 ShyID 信息。</p>
    </section>

    <p v-if="error" class="form-error" role="alert">{{ error }}</p>
    <p v-if="loading" class="muted">正在读取…</p>

    <ul v-if="apps.length" class="app-list">
      <li v-for="app in apps" :key="app.appId" class="app-row">
        <img v-if="app.logoUrl" class="app-logo" :src="app.logoUrl" alt="" />
        <div v-else class="app-logo app-logo-placeholder" aria-hidden="true">
          {{ app.name.slice(0, 1) }}
        </div>
        <div class="app-body">
          <p class="app-name">{{ app.name }}</p>
          <a v-if="app.homepageUrl" class="small" :href="app.homepageUrl" target="_blank" rel="noopener">
            {{ app.homepageUrl }}
          </a>
          <span v-else class="muted small">没有填写主页</span>
        </div>
        <button class="btn btn-danger" type="button" @click="revoke(app)">撤销授权</button>
      </li>
    </ul>

    <p v-else-if="!loading" class="muted">
      还没有 Shy港停靠你的 ShyID。用 ShyID 登录一个应用后，它会出现在这里。
    </p>
  </AccountLayout>
</template>

<style scoped>
.app-list {
  margin: var(--space-4) 0 0;
  padding: 0;
  list-style: none;
}

.app-row {
  display: flex;
  align-items: center;
  gap: var(--space-4);
  padding: var(--space-4) 0;
  border-bottom: 1px solid var(--color-line);
}

.app-logo {
  width: 44px;
  height: 44px;
  border-radius: 10px;
  object-fit: cover;
  border: 1px solid var(--color-line);
}

.app-logo-placeholder {
  display: grid;
  place-items: center;
  background: rgba(217, 85, 126, 0.12);
  color: var(--color-rose);
  font-family: var(--font-display);
  font-size: 20px;
}

.app-body {
  display: flex;
  flex: 1;
  flex-direction: column;
  min-width: 0;
}

.app-name {
  font-weight: 600;
}

.app-body a {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
</style>
