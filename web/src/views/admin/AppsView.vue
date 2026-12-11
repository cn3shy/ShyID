<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { adminApi } from '@/api/admin'
import { ApiError } from '@/api/http'
import type { AdminApp } from '@/api/types'

const apps = ref<AdminApp[]>([])
const loading = ref(false)
const creating = ref(false)
const form = reactive({ id: '', name: '', type: 'THIRD_PARTY' })

async function load() {
  loading.value = true
  try {
    apps.value = await adminApi.apps()
  } catch (err) {
    ElMessage.error(err instanceof ApiError ? err.message : '应用列表加载失败。')
  } finally {
    loading.value = false
  }
}

async function create() {
  if (!form.name.trim()) {
    ElMessage.warning('请填写应用名称。')
    return
  }
  creating.value = true
  try {
    await adminApi.createApp({
      id: form.id.trim() || undefined,
      name: form.name.trim(),
      type: form.type,
    })
    form.id = ''
    form.name = ''
    await load()
  } catch (err) {
    ElMessage.error(err instanceof ApiError ? err.message : '创建应用失败。')
  } finally {
    creating.value = false
  }
}

async function toggle(app: AdminApp) {
  const next = app.status === 'ACTIVE' ? 'DISABLED' : 'ACTIVE'
  if (next === 'DISABLED') {
    try {
      await ElMessageBox.confirm(`停用「${app.name}」？`, '停用应用', { type: 'warning' })
    } catch {
      return
    }
  }
  try {
    await adminApi.updateApp(app.id, { status: next })
    await load()
  } catch (err) {
    ElMessage.error(err instanceof ApiError ? err.message : '操作失败。')
  }
}

onMounted(load)
</script>

<template>
  <section>
    <h1 class="admin-page-title">Shy港（应用）</h1>
    <p class="form-sub">注册应用、查看停靠编号、启停接入。</p>

    <el-form inline class="admin-toolbar" @submit.prevent="create">
      <el-form-item label="应用 ID">
        <el-input v-model="form.id" placeholder="留空自动生成" maxlength="32" style="width: 180px" />
      </el-form-item>
      <el-form-item label="名称" required>
        <el-input v-model="form.name" maxlength="64" style="width: 200px" />
      </el-form-item>
      <el-form-item label="类型">
        <el-select v-model="form.type" style="width: 130px">
          <el-option label="第三方" value="THIRD_PARTY" />
          <el-option label="自有" value="FIRST_PARTY" />
          <el-option label="服务型" value="SERVICE" />
        </el-select>
      </el-form-item>
      <el-form-item>
        <el-button type="primary" native-type="submit" :loading="creating">创建 Shy港</el-button>
      </el-form-item>
    </el-form>

    <el-table v-loading="loading" :data="apps" empty-text="还没有 Shy港。">
      <el-table-column label="应用" min-width="200">
        <template #default="{ row }">
          <strong>{{ row.name }}</strong>
          <span class="mono muted" style="margin-left: 8px">{{ row.id }}</span>
        </template>
      </el-table-column>
      <el-table-column label="停靠编号" min-width="140">
        <template #default="{ row }">
          <span class="mono">{{ row.dockNo }}</span>
        </template>
      </el-table-column>
      <el-table-column prop="type" label="类型" width="130" />
      <el-table-column label="状态" width="110">
        <template #default="{ row }">
          <el-tag size="small" :type="row.status === 'ACTIVE' ? 'success' : 'danger'">
            {{ row.status }}
          </el-tag>
        </template>
      </el-table-column>
      <el-table-column label="操作" width="200" fixed="right">
        <template #default="{ row }">
          <el-button size="small" @click="toggle(row as AdminApp)">
            {{ row.status === 'ACTIVE' ? '停用' : '启用' }}
          </el-button>
          <RouterLink :to="{ name: 'admin-clients', query: { appId: row.id } }">
            <el-button size="small">客户端</el-button>
          </RouterLink>
        </template>
      </el-table-column>
    </el-table>
  </section>
</template>
