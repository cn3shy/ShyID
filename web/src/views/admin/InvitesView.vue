<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { adminApi } from '@/api/admin'
import { ApiError } from '@/api/http'
import type { AdminInvite } from '@/api/types'

const invites = ref<AdminInvite[]>([])
const maxUses = ref(1)
const createdCode = ref('')
const error = ref('')
const loading = ref(false)

function formatDate(value: string | null): string {
  if (!value) {
    return '不过期'
  }
  return new Intl.DateTimeFormat('zh-CN', { dateStyle: 'medium' }).format(new Date(value))
}

async function load() {
  loading.value = true
  error.value = ''
  try {
    invites.value = await adminApi.invites()
  } catch (err) {
    error.value = err instanceof ApiError ? err.message : '邀请码列表加载失败。'
  } finally {
    loading.value = false
  }
}

async function create() {
  error.value = ''
  createdCode.value = ''
  try {
    const result = await adminApi.createInvite({ maxUses: maxUses.value })
    createdCode.value = result.code
    await load()
  } catch (err) {
    error.value = err instanceof ApiError ? err.message : '创建邀请码失败。'
  }
}

async function toggle(invite: AdminInvite) {
  error.value = ''
  try {
    await adminApi.setInviteDisabled(invite.codeHash, !invite.disabled)
    await load()
  } catch (err) {
    error.value = err instanceof ApiError ? err.message : '操作失败。'
  }
}

async function remove(invite: AdminInvite) {
  if (!window.confirm('删除这个邀请码？')) {
    return
  }
  error.value = ''
  try {
    await adminApi.deleteInvite(invite.codeHash)
    await load()
  } catch (err) {
    error.value = err instanceof ApiError ? err.message : '删除失败。'
  }
}

onMounted(load)
</script>

<template>
  <section>
    <h1 class="admin-page-title">邀请码</h1>
    <p class="form-sub">明文只在创建时显示一次；库里只存哈希。</p>

    <form class="admin-form" @submit.prevent="create">
      <div class="field">
        <label for="maxUses">可用次数</label>
        <input id="maxUses" v-model.number="maxUses" type="number" min="1" max="1000" />
      </div>
      <button class="btn btn-beacon" type="submit">生成邀请码</button>
    </form>

    <p v-if="error" class="form-error" role="alert">{{ error }}</p>
    <p v-if="createdCode" class="admin-message" role="status">
      新邀请码只显示一次：<code>{{ createdCode }}</code>
    </p>

    <p v-if="loading" class="muted" style="margin-top: 24px">正在读取…</p>

    <table v-else class="admin-table" style="margin-top: 24px">
      <thead>
        <tr><th>哈希前缀</th><th>已用 / 上限</th><th>有效期</th><th>状态</th><th>操作</th></tr>
      </thead>
      <tbody>
        <tr v-for="invite in invites" :key="invite.codeHash">
          <td class="mono">{{ invite.codeHash.slice(0, 12) }}…</td>
          <td>{{ invite.usedCount }} / {{ invite.maxUses }}</td>
          <td>{{ formatDate(invite.expiresAt) }}</td>
          <td :class="invite.disabled ? 'status-off' : 'status-on'">
            {{ invite.disabled ? '已停用' : '可用' }}
          </td>
          <td>
            <div class="admin-actions">
              <button class="btn btn-quiet" type="button" @click="toggle(invite)">
                {{ invite.disabled ? '启用' : '停用' }}
              </button>
              <button class="btn btn-danger" type="button" @click="remove(invite)">删除</button>
            </div>
          </td>
        </tr>
        <tr v-if="!invites.length">
          <td colspan="5" class="muted">还没有邀请码。生成一个邀请第一个 Shy友。</td>
        </tr>
      </tbody>
    </table>
  </section>
</template>
