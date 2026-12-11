<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { ElMessage } from 'element-plus'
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
const loading = ref(false)
const saving = ref(false)

function valueFor(key: string): string {
  return items.value.find((item) => item.key === key)?.valueJson ?? 'null'
}

function onInput(value: string, key: string) {
  setValue(key, value)
}

function setValue(key: string, value: string) {
  const existing = items.value.find((item) => item.key === key)
  if (existing) {
    existing.valueJson = value
  } else {
    items.value.push({ key, valueJson: value })
  }
}

async function load() {
  loading.value = true
  try {
    items.value = await adminApi.settings()
  } catch (err) {
    ElMessage.error(err instanceof ApiError ? err.message : '设置加载失败。')
  } finally {
    loading.value = false
  }
}

async function save() {
  saving.value = true
  try {
    items.value = await adminApi.updateSettings(items.value)
    ElMessage.success('设置已保存。')
  } catch (err) {
    ElMessage.error(err instanceof ApiError ? err.message : '设置保存失败。')
  } finally {
    saving.value = false
  }
}

onMounted(load)
</script>

<template>
  <section v-loading="loading">
    <h1 class="admin-page-title">设置</h1>
    <p class="form-sub">值必须是合法 JSON；只有白名单内的键可以写入。</p>

    <el-form class="settings-grid" label-position="top" @submit.prevent="save">
      <el-form-item v-for="entry in knownKeys" :key="entry.key" :label="entry.label">
        <el-input
          :model-value="valueFor(entry.key)"
          :placeholder="entry.hint"
          @input="onInput($event, entry.key)"
        />
        <span class="field-hint mono">{{ entry.key }} · {{ entry.hint }}</span>
      </el-form-item>
      <el-button type="primary" native-type="submit" :loading="saving">保存设置</el-button>
    </el-form>
  </section>
</template>

<style scoped>
.settings-grid {
  max-width: 640px;
  margin-top: var(--space-5);
}
</style>
