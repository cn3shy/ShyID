<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import PageHeader from '@/components/PageHeader.vue'
import { appsApi } from '@/api/apps'
import { ApiError } from '@/api/http'
import type { MyApp } from '@/api/types'

const apps = ref<MyApp[]>([])
const loading = ref(false)

async function load() {
  loading.value = true
  try {
    apps.value = await appsApi.listMine()
  } catch (err) {
    ElMessage.error(err instanceof ApiError ? err.message : '已授权应用加载失败。')
  } finally {
    loading.value = false
  }
}

async function revoke(app: MyApp) {
  try {
    await ElMessageBox.confirm(`撤销「${app.name}」对你 ShyID 的访问？`, '撤销授权', {
      type: 'warning',
    })
  } catch {
    return
  }
  try {
    await appsApi.revoke(app.appId)
    await load()
  } catch (err) {
    ElMessage.error(err instanceof ApiError ? err.message : '撤销失败，请稍后再试。')
  }
}

onMounted(load)
</script>

<template>
  <PageHeader title="已授权应用" description="这些应用可以读取你授权的 ShyID 信息。" />

  <div v-loading="loading" class="page-card app-area">
    <template v-if="apps.length">
      <ul class="app-list">
        <li v-for="app in apps" :key="app.appId" class="app-row">
          <img v-if="app.logoUrl" class="app-logo" :src="app.logoUrl" alt="" />
          <div v-else class="app-logo app-logo-placeholder" aria-hidden="true">
            {{ app.name.slice(0, 1) }}
          </div>
          <div class="app-body">
            <p class="app-name">{{ app.name }}</p>
            <a
              v-if="app.homepageUrl"
              class="small"
              :href="app.homepageUrl"
              target="_blank"
              rel="noopener"
            >
              {{ app.homepageUrl }}
            </a>
            <span v-else class="muted small">没有填写主页</span>
            <div class="scope-row">
              <el-tag v-for="scope in app.scopes" :key="scope" size="small" effect="plain">
                {{ scope }}
              </el-tag>
            </div>
            <p v-if="app.lastUsedAt" class="muted small">
              最近使用：{{ new Date(app.lastUsedAt).toLocaleString('zh-CN') }}
            </p>
          </div>
          <el-button type="danger" plain size="small" @click="revoke(app)">撤销授权</el-button>
        </li>
      </ul>
    </template>

    <el-empty
      v-else-if="!loading"
      description="还没有应用获得你的授权。用 ShyID 登录一个应用后，它会出现在这里。"
    />
  </div>
</template>

<style scoped>
.app-area {
  min-height: 96px;
}

.app-list {
  margin: 0;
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

.app-row:last-child {
  border-bottom: none;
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

.scope-row {
  display: flex;
  flex-wrap: wrap;
  gap: 4px;
  margin-top: 6px;
}

.app-body a {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
</style>
