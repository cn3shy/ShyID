<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { useRoute } from 'vue-router'
import { docksApi } from '@/api/docks'
import { ApiError } from '@/api/http'
import type { DockInfo } from '@/api/types'

const route = useRoute()
const dockNo = ref('')
const info = ref<DockInfo | null>(null)
const invalid = ref(false)
const loading = ref(true)

function formatDate(value: string): string {
  return new Intl.DateTimeFormat('zh-CN', { dateStyle: 'long' }).format(new Date(value))
}

onMounted(async () => {
  const param = route.params.dockNo
  dockNo.value = typeof param === 'string' ? param : ''
  try {
    info.value = await docksApi.verify(dockNo.value)
  } catch (err) {
    if (err instanceof ApiError && err.status === 429) {
      invalid.value = false
      loading.value = false
      return
    }
    invalid.value = true
  } finally {
    loading.value = false
  }
})
</script>

<template>
  <main class="dock-page">
    <header class="dock-header">
      <RouterLink to="/login" class="brand-mark">ShyID</RouterLink>
    </header>

    <section v-loading="loading" class="dock-card-wrap">
      <div v-if="info" class="dock-card">
        <div class="dock-status">
          <span class="status-dot" aria-hidden="true"></span>
          已停靠
        </div>
        <div class="dock-app">
          <img v-if="info.logoUrl" class="dock-logo" :src="info.logoUrl" alt="" />
          <div v-else class="dock-logo dock-logo-placeholder" aria-hidden="true">
            {{ info.appName.slice(0, 1) }}
          </div>
          <div>
            <h1>{{ info.appName }}</h1>
            <a v-if="info.homepageUrl" class="small" :href="info.homepageUrl" target="_blank" rel="noopener">
              {{ info.homepageUrl }}
            </a>
          </div>
        </div>
        <dl class="dock-meta">
          <div>
            <dt>停靠编号</dt>
            <dd class="mono">{{ info.dockNo }}</dd>
          </div>
          <div>
            <dt>停靠时间</dt>
            <dd>{{ formatDate(info.dockedAt) }}</dd>
          </div>
        </dl>
        <p class="dock-badge-hint small muted">
          这个 Shy港 已接入「ShyID 登录」。你可以在它的站点页脚点击停靠徽章回到本页验证编号。
        </p>
      </div>

      <div v-else-if="invalid" class="dock-card dock-card-empty">
        <el-result icon="info" title="编号无效或已离港"
          sub-title="这个编号不存在、已被停用，或徽章展示已被关闭。" />
      </div>

      <div v-else-if="!loading" class="dock-card dock-card-empty">
        <el-result icon="warning" title="请求太频繁" sub-title="请稍后再试。" />
      </div>
    </section>

    <footer class="dock-foot">
      <p class="small muted">
        该编号由 ShyID 签发，仅表示技术接入，不代表 ShyID 对业务内容的认可。
      </p>
    </footer>
  </main>
</template>

<style scoped>
.dock-page {
  display: flex;
  flex-direction: column;
  min-height: 100vh;
  background:
    radial-gradient(900px 420px at 85% -10%, rgba(217, 85, 126, 0.11), transparent 62%),
    var(--color-surface);
}

.dock-header {
  padding: var(--space-5) clamp(16px, 5vw, 64px);
  border-bottom: 1px solid var(--color-line);
}

.dock-card-wrap {
  flex: 1;
  display: flex;
  align-items: center;
  justify-content: center;
  padding: var(--space-6);
}

.dock-card {
  width: min(560px, 100%);
  padding: var(--space-6);
  border: 1px solid var(--color-line);
  background: #fffdfd;
}

.dock-card-empty {
  display: grid;
  place-items: center;
}

.dock-status {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  padding: 2px 10px;
  border: 1px solid rgba(47, 107, 98, 0.4);
  color: var(--color-jade);
  font-size: 13px;
}

.status-dot {
  width: 6px;
  height: 6px;
  border-radius: var(--radius-pill);
  background: var(--color-jade);
}

.dock-app {
  display: flex;
  align-items: center;
  gap: var(--space-4);
  margin-top: var(--space-5);
}

.dock-app h1 {
  font-family: var(--font-display);
  font-size: 26px;
  font-weight: 400;
}

.dock-logo {
  width: 52px;
  height: 52px;
  border-radius: 10px;
  object-fit: cover;
  border: 1px solid var(--color-line);
}

.dock-logo-placeholder {
  display: grid;
  place-items: center;
  background: rgba(217, 85, 126, 0.12);
  color: var(--color-rose);
  font-family: var(--font-display);
  font-size: 24px;
}

.dock-meta {
  display: flex;
  flex-wrap: wrap;
  gap: var(--space-6);
  margin: var(--space-5) 0 0;
  padding-top: var(--space-4);
  border-top: 1px solid var(--color-line);
}

.dock-meta dt {
  color: var(--color-silt);
  font-size: 12px;
}

.dock-meta dd {
  margin: 2px 0 0;
}

.dock-badge-hint {
  margin-top: var(--space-5);
}

.dock-foot {
  padding: var(--space-5);
  text-align: center;
}
</style>
