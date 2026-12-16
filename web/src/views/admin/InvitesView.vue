<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import PageHeader from '@/components/PageHeader.vue'
import { adminApi } from '@/api/admin'
import { ApiError } from '@/api/http'
import type { AdminInvite } from '@/api/types'

const invites = ref<AdminInvite[]>([])
const maxUses = ref(1)
const loading = ref(false)
const creating = ref(false)

function formatDate(value: string | null): string {
  if (!value) {
    return '不过期'
  }
  return new Intl.DateTimeFormat('zh-CN', { dateStyle: 'medium' }).format(new Date(value))
}

async function load() {
  loading.value = true
  try {
    invites.value = await adminApi.invites()
  } catch (err) {
    ElMessage.error(err instanceof ApiError ? err.message : '邀请码列表加载失败。')
  } finally {
    loading.value = false
  }
}

async function create() {
  creating.value = true
  try {
    const result = await adminApi.createInvite({ maxUses: maxUses.value })
    await ElMessageBox.alert(result.code, '新邀请码只显示一次', {
      confirmButtonText: '我已保存',
    })
    await load()
  } catch (err) {
    ElMessage.error(err instanceof ApiError ? err.message : '创建邀请码失败。')
  } finally {
    creating.value = false
  }
}

async function toggle(invite: AdminInvite) {
  try {
    await adminApi.setInviteDisabled(invite.codeHash, !invite.disabled)
    await load()
  } catch (err) {
    ElMessage.error(err instanceof ApiError ? err.message : '操作失败。')
  }
}

async function remove(invite: AdminInvite) {
  try {
    await ElMessageBox.confirm('删除这个邀请码？', '删除邀请码', { type: 'warning' })
  } catch {
    return
  }
  try {
    await adminApi.deleteInvite(invite.codeHash)
    await load()
  } catch (err) {
    ElMessage.error(err instanceof ApiError ? err.message : '删除失败。')
  }
}

onMounted(load)
</script>

<template>
  <section>
    <PageHeader title="邀请码" description="明文只在创建时显示一次；库里只存哈希。" />

    <el-form inline class="workspace-toolbar" @submit.prevent="create">
      <el-form-item label="可用次数">
        <el-input-number v-model="maxUses" :min="1" :max="1000" />
      </el-form-item>
      <el-form-item>
        <el-button type="primary" native-type="submit" :loading="creating">生成邀请码</el-button>
      </el-form-item>
    </el-form>

    <div class="table-wrap">
      <el-table
        v-loading="loading"
        :data="invites"
        empty-text="还没有邀请码。生成一个邀请第一个 Shy友。"
      >
        <el-table-column label="哈希前缀" min-width="140">
          <template #default="{ row }">
            <span class="mono">{{ row.codeHash.slice(0, 12) }}…</span>
          </template>
        </el-table-column>
        <el-table-column label="已用 / 上限" width="110">
          <template #default="{ row }">{{ row.usedCount }} / {{ row.maxUses }}</template>
        </el-table-column>
        <el-table-column label="有效期" min-width="110">
          <template #default="{ row }">{{ formatDate(row.expiresAt) }}</template>
        </el-table-column>
        <el-table-column label="状态" width="100">
          <template #default="{ row }">
            <el-tag size="small" :type="row.disabled ? 'danger' : 'success'">
              {{ row.disabled ? '已停用' : '可用' }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="150" fixed="right">
          <template #default="{ row }">
            <el-button size="small" @click="toggle(row as AdminInvite)">
              {{ row.disabled ? '启用' : '停用' }}
            </el-button>
            <el-button size="small" type="danger" plain @click="remove(row as AdminInvite)">删除</el-button>
          </template>
        </el-table-column>
      </el-table>
    </div>
  </section>
</template>
