<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { adminApi } from '@/api/admin'
import { ApiError } from '@/api/http'
import type { SettingItem } from '@/api/types'

const knownKeys = [
  { key: 'registration.mode', label: '注册模式', hint: '"INVITE_ONLY" / "CLOSED" / "OPEN"' },
  { key: 'points.signupReward', label: '注册奖励光点', hint: '例如 5' },
  { key: 'points.checkinReward', label: '签到基础光点', hint: '例如 5' },
  { key: 'points.defaultSpendLimit', label: '默认消费上限', hint: '例如 1000' },
  { key: 'mfa.adminRequired', label: '管理员强制 TOTP', hint: 'true / false' },
  { key: 'badge.enabled', label: '展示停靠徽章', hint: 'true / false' },
]

const items = ref<SettingItem[]>([])
const error = ref('')
const saved = ref(false)
const loading = ref(false)

function valueFor(key: string): string {
  return items.value.find((item) => item.key === key)?.valueJson ?? 'null'
}

function onInput(event: Event, key: string) {
  setValue(key, (event.target as HTMLInputElement).value)
}

function setValue(key: string, value: string) {
  const existing = items.value.find((item) => item.key === key)
  if (existing) {
    existing.valueJson = value
  } else {
    items.value.push({ key, valueJson: value })
  }
  saved.value = false
}

async function load() {
  loading.value = true
  error.value = ''
  try {
    items.value = await adminApi.settings()
  } catch (err) {
    error.value = err instanceof ApiError ? err.message : '设置加载失败。'
  } finally {
    loading.value = false
  }
}

async function save() {
  error.value = ''
  saved.value = false
  try {
    items.value = await adminApi.updateSettings(items.value)
    saved.value = true
  } catch (err) {
    error.value = err instanceof ApiError ? err.message : '设置保存失败。'
  }
}

onMounted(load)
</script>

<template>
  <section>
    <h1 class="admin-page-title">设置</h1>
    <p class="form-sub">值必须是合法 JSON；只有白名单内的键可以写入。</p>

    <p v-if="error" class="form-error" role="alert">{{ error }}</p>
    <p v-if="saved" class="admin-message" role="status">设置已保存。</p>
    <p v-if="loading" class="muted">正在读取…</p>

    <form class="settings-grid" @submit.prevent="save">
      <label v-for="entry in knownKeys" :key="entry.key" class="field">
        <span>{{ entry.label }}</span>
        <input
          :value="valueFor(entry.key)"
          :placeholder="entry.hint"
          @input="onInput($event, entry.key)"
        />
        <span class="field-hint mono">{{ entry.key }} · {{ entry.hint }}</span>
      </label>
      <button class="btn btn-beacon" type="submit">保存设置</button>
    </form>
  </section>
</template>

<style scoped>
.settings-grid {
  display: grid;
  gap: var(--space-4);
  max-width: 640px;
  margin-top: var(--space-5);
}
</style>
