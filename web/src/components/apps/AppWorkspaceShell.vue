<script setup lang="ts">
import { computed, ref } from 'vue'
import type { AdminApp } from '@/api/types'

const props = withDefaults(defineProps<{
  apps: AdminApp[]
  selectedAppId: string
  emptyText?: string
  filterPlaceholder?: string
}>(), {
  emptyText: '还没有应用',
  filterPlaceholder: '筛选应用名称 / ID / 归属人',
})

const emit = defineEmits<{
  'update:selectedAppId': [value: string]
}>()

const keyword = ref('')
const filteredApps = computed(() => {
  const value = keyword.value.trim().toLowerCase()
  if (!value) {
    return props.apps
  }
  return props.apps.filter((app) =>
    [app.name, app.id, app.ownerDisplayName, app.ownerUsername]
      .filter(Boolean)
      .some((field) => field!.toLowerCase().includes(value)),
  )
})
</script>

<template>
  <div class="app-workspace">
    <aside class="page-card app-workspace-sidebar">
      <el-input
        v-if="apps.length > 4"
        v-model="keyword"
        clearable
        size="small"
        :placeholder="filterPlaceholder"
      />
      <div class="app-workspace-list">
        <button
          v-for="app in filteredApps"
          :key="app.id"
          type="button"
          class="app-workspace-item"
          :class="{ active: app.id === selectedAppId }"
          @click="emit('update:selectedAppId', app.id)"
        >
          <strong>{{ app.name }}</strong>
          <span class="mono small muted">{{ app.id }}</span>
          <span v-if="$slots['item-meta']" class="app-workspace-meta">
            <slot name="item-meta" :app="app" />
          </span>
        </button>
        <el-empty
          v-if="!apps.length"
          :description="emptyText"
          :image-size="60"
        />
        <el-empty
          v-else-if="!filteredApps.length"
          description="没有匹配的应用"
          :image-size="60"
        />
      </div>
    </aside>

    <div v-if="selectedAppId" class="app-workspace-detail">
      <slot />
    </div>
    <div v-else class="page-card app-workspace-empty">
      <el-empty :description="emptyText" />
    </div>
  </div>
</template>

<style scoped>
.app-workspace {
  display: grid;
  grid-template-columns: 270px minmax(0, 1fr);
  gap: var(--space-4);
  align-items: start;
}

.app-workspace-sidebar {
  display: flex;
  flex-direction: column;
  gap: 10px;
  padding: 12px;
  position: sticky;
  top: 16px;
}

.app-workspace-list {
  display: flex;
  flex-direction: column;
  gap: 8px;
  max-height: calc(100vh - 180px);
  overflow-y: auto;
}

.app-workspace-item {
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  gap: 5px;
  width: 100%;
  padding: 12px;
  border: 1px solid var(--color-line);
  border-radius: 12px;
  background: transparent;
  cursor: pointer;
  text-align: left;
}

.app-workspace-item:hover {
  border-color: rgba(227, 93, 118, 0.5);
}

.app-workspace-item.active {
  border-color: var(--color-beacon);
  background: rgba(227, 93, 118, 0.08);
}

.app-workspace-meta {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
  align-items: center;
  font-size: 12px;
}

.app-workspace-detail {
  min-width: 0;
}

.app-workspace-empty {
  min-height: 240px;
  display: grid;
  place-items: center;
}

@media (max-width: 900px) {
  .app-workspace {
    grid-template-columns: 1fr;
  }

  .app-workspace-sidebar {
    position: static;
  }

  .app-workspace-list {
    max-height: 320px;
  }
}
</style>
