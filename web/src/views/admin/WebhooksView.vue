<script setup lang="ts">
import { onMounted, reactive, ref, watch } from 'vue'
import { useRoute } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { adminApi } from '@/api/admin'
import { webhookApi, type AppWebhook, type WebhookDelivery } from '@/api/webhooks'
import { ApiError } from '@/api/http'
import type { AdminApp } from '@/api/types'

const EVENT_OPTIONS = [
  'user.created', 'user.disabled', 'user.deleted', 'vip.changed',
  'app_membership.changed', 'payment.paid',
]

const route = useRoute()
const apps = ref<AdminApp[]>([])
const selectedAppId = ref('')
const webhooks = ref<AppWebhook[]>([])
const loading = ref(false)
const createOpen = ref(false)
const createForm = reactive({ url: '', events: ['vip.changed'] as string[] })
const secret = ref('')
const deliveries = ref<WebhookDelivery[]>([])
const deliveriesWebhook = ref<number | null>(null)

async function loadApps() {
  apps.value = await adminApi.apps()
  const fromQuery = typeof route.query.appId === 'string' ? route.query.appId : ''
  selectedAppId.value =
    apps.value.find((app) => app.id === fromQuery)?.id ?? apps.value[0]?.id ?? ''
}

async function loadWebhooks() {
  if (!selectedAppId.value) {
    webhooks.value = []
    return
  }
  loading.value = true
  try {
    webhooks.value = await webhookApi.list(selectedAppId.value)
  } catch (err) {
    ElMessage.error(err instanceof ApiError ? err.message : 'Webhook 加载失败。')
  } finally {
    loading.value = false
  }
}

async function create() {
  if (!createForm.url.trim()) {
    ElMessage.warning('填写 HTTPS 回调地址。')
    return
  }
  try {
    const result = await webhookApi.create(selectedAppId.value, {
      url: createForm.url.trim(),
      events: createForm.events,
    })
    secret.value = result.secret
    createOpen.value = false
    await loadWebhooks()
    await ElMessageBox.alert(result.secret, '签名密钥只显示一次', {
      confirmButtonText: '我已保存',
    })
  } catch (err) {
    ElMessage.error(err instanceof ApiError ? err.message : '创建失败。')
  }
}

async function toggle(webhook: AppWebhook) {
  try {
    await webhookApi.toggle(selectedAppId.value, webhook.id, !webhook.enabled)
    await loadWebhooks()
  } catch (err) {
    ElMessage.error(err instanceof ApiError ? err.message : '操作失败。')
  }
}

async function remove(webhook: AppWebhook) {
  try {
    await ElMessageBox.confirm('删除这个 Webhook 及其投递记录？', '删除', { type: 'warning' })
  } catch {
    return
  }
  try {
    await webhookApi.remove(selectedAppId.value, webhook.id)
    await loadWebhooks()
  } catch (err) {
    ElMessage.error(err instanceof ApiError ? err.message : '删除失败。')
  }
}

async function showDeliveries(webhook: AppWebhook) {
  deliveriesWebhook.value = webhook.id
  try {
    deliveries.value = await webhookApi.deliveries(selectedAppId.value, webhook.id)
  } catch (err) {
    ElMessage.error(err instanceof ApiError ? err.message : '投递记录加载失败。')
  }
}

watch(selectedAppId, loadWebhooks)

onMounted(async () => {
  try {
    await loadApps()
    await loadWebhooks()
  } catch (err) {
    ElMessage.error(err instanceof ApiError ? err.message : '应用列表加载失败。')
  }
})
</script>

<template>
  <section>
    <h1 class="admin-page-title">Webhook</h1>
    <p class="form-sub">
      事件回调：HMAC-SHA256 签名投递，仅 HTTPS 公网地址，失败退避重试后死信。
    </p>

    <el-form inline class="admin-toolbar">
      <el-form-item label="Shy港">
        <el-select v-model="selectedAppId" style="width: 260px">
          <el-option
            v-for="app in apps"
            :key="app.id"
            :label="`${app.name}（${app.id}）`"
            :value="app.id"
          />
        </el-select>
      </el-form-item>
      <el-form-item>
        <el-button type="primary" @click="createOpen = true">新建 Webhook</el-button>
      </el-form-item>
    </el-form>

    <el-table v-loading="loading" :data="webhooks" empty-text="这个 Shy港 还没有 Webhook。">
      <el-table-column label="URL" min-width="260">
        <template #default="{ row }">
          <span class="mono small">{{ row.url }}</span>
        </template>
      </el-table-column>
      <el-table-column label="事件" min-width="180">
        <template #default="{ row }">
          <span class="mono small">{{ row.events }}</span>
        </template>
      </el-table-column>
      <el-table-column label="状态" width="90">
        <template #default="{ row }">
          <el-tag size="small" :type="row.enabled ? 'success' : 'info'">
            {{ row.enabled ? '启用' : '停用' }}
          </el-tag>
        </template>
      </el-table-column>
      <el-table-column label="操作" width="220" fixed="right">
        <template #default="{ row }">
          <el-button size="small" @click="showDeliveries(row as AppWebhook)">投递</el-button>
          <el-button size="small" @click="toggle(row as AppWebhook)">
            {{ row.enabled ? '停用' : '启用' }}
          </el-button>
          <el-button size="small" type="danger" plain @click="remove(row as AppWebhook)">
            删除
          </el-button>
        </template>
      </el-table-column>
    </el-table>

    <div v-if="deliveriesWebhook" class="block-head">
      <h2 class="block-title">投递记录（Webhook #{{ deliveriesWebhook }}）</h2>
    </div>
    <el-table v-if="deliveriesWebhook" :data="deliveries" empty-text="还没有投递记录。">
      <el-table-column prop="eventType" label="事件" min-width="140" />
      <el-table-column label="状态" width="100">
        <template #default="{ row }">
          <el-tag size="small" :type="row.status === 'SUCCESS' ? 'success'
            : row.status === 'DEAD' ? 'danger' : 'warning'">
            {{ row.status }}
          </el-tag>
        </template>
      </el-table-column>
      <el-table-column prop="attempts" label="尝试" width="70" />
      <el-table-column label="错误" min-width="180">
        <template #default="{ row }">
          <span class="mono small">{{ row.lastError ?? '—' }}</span>
        </template>
      </el-table-column>
    </el-table>

    <el-dialog v-model="createOpen" title="新建 Webhook" width="520px">
      <el-form label-position="top">
        <el-form-item label="回调地址（HTTPS 公网）" required>
          <el-input v-model="createForm.url" placeholder="https://app.example.com/webhooks/shyid" />
        </el-form-item>
        <el-form-item label="订阅事件">
          <el-checkbox-group v-model="createForm.events">
            <el-checkbox v-for="event in EVENT_OPTIONS" :key="event" :value="event">
              {{ event }}
            </el-checkbox>
          </el-checkbox-group>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="createOpen = false">取消</el-button>
        <el-button type="primary" @click="create">创建</el-button>
      </template>
    </el-dialog>
  </section>
</template>

<style scoped>
.block-head {
  margin-top: var(--space-6);
}

.block-title {
  font-size: 18px;
  font-weight: 600;
}
</style>
