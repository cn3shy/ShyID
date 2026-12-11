<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { adminApi } from '@/api/admin'
import { pointsAdminApi } from '@/api/pointsAdmin'
import { ApiError } from '@/api/http'
import type { AdminUser, PointTransaction } from '@/api/types'

const user = ref<AdminUser | null>(null)
const items = ref<PointTransaction[]>([])
const total = ref(0)
const page = ref(1)
const pageSize = 20
const balance = ref<number | null>(null)
const loading = ref(false)
const searchForm = reactive({ userId: '' })
const adjustForm = reactive({ amount: 0, reason: '', idemKey: '' })
const adjusting = ref(false)

const SOURCE_LABELS: Record<string, string> = {
  SIGNUP: '注册奖励',
  CHECKIN: '亮一下',
  ADMIN: '管理员调整',
  APP: 'Shy港',
  CARD: '卡密',
  VIP_MULTIPLIER: 'Shine 加成',
}

function formatTime(value: string): string {
  return new Intl.DateTimeFormat('zh-CN', { dateStyle: 'short', timeStyle: 'short' }).format(
    new Date(value),
  )
}

function sourceLabel(txn: PointTransaction): string {
  return SOURCE_LABELS[txn.source] ?? txn.source
}

async function load() {
  if (!searchForm.userId.trim()) {
    ElMessage.warning('输入用户 ID。')
    return
  }
  loading.value = true
  try {
    const result = await pointsAdminApi.overview(searchForm.userId.trim(), page.value, pageSize)
    balance.value = result.balance
    items.value = result.items
    total.value = result.total
    const users = await adminApi.users(searchForm.userId.trim(), 1, 1)
    user.value = users.items[0] ?? null
  } catch (err) {
    ElMessage.error(err instanceof ApiError ? err.message : '积分数据加载失败。')
  } finally {
    loading.value = false
  }
}

async function adjust() {
  if (!searchForm.userId.trim() || !adjustForm.reason.trim() || !adjustForm.idemKey.trim()) {
    ElMessage.warning('调整需要用户 ID、原因和幂等键。')
    return
  }
  if (adjustForm.amount === 0) {
    ElMessage.warning('调整额不能为 0。')
    return
  }
  try {
    const result = await pointsAdminApi.adjust(searchForm.userId.trim(), {
      amount: adjustForm.amount,
      reason: adjustForm.reason.trim(),
    }, adjustForm.idemKey.trim())
    balance.value = result.balance
    ElMessage.success(`已调整，当前余额 ${result.balance}。`)
    page.value = 1
    await load()
  } catch (err) {
    ElMessage.error(err instanceof ApiError ? err.message : '调整失败。')
  }
}

async function newIdemKey() {
  adjustForm.idemKey = crypto.randomUUID()
  ElMessage.success('已生成新的幂等键。')
}

onMounted(() => {
  adjustForm.idemKey = crypto.randomUUID()
})

async function confirmAdjust() {
  try {
    await ElMessageBox.confirm(
      `${adjustForm.amount > 0 ? '发放' : '扣减'} ${Math.abs(adjustForm.amount)} 光点，原因「${adjustForm.reason}」？`,
      '确认调整',
      { type: 'warning' },
    )
  } catch {
    return
  }
  await adjust()
}
</script>

<template>
  <section>
    <h1 class="admin-page-title">光点（积分）</h1>
    <p class="form-sub">查看 Shy友 的光点余额与流水，手动调整必须填写原因和幂等键。</p>

    <el-form inline class="admin-toolbar" @submit.prevent="load">
      <el-form-item label="用户 ID">
        <el-input v-model="searchForm.userId" style="width: 300px" placeholder="users.id（UUID）" />
      </el-form-item>
      <el-form-item>
        <el-button type="primary" native-type="submit" :loading="loading">查询</el-button>
      </el-form-item>
    </el-form>

    <el-form inline class="admin-toolbar" @submit.prevent="confirmAdjust">
      <el-form-item label="调整额（正发负扣）">
        <el-input-number v-model="adjustForm.amount" :step="10" style="width: 150px" />
      </el-form-item>
      <el-form-item label="原因" required>
        <el-input v-model="adjustForm.reason" maxlength="255" style="width: 220px" />
      </el-form-item>
      <el-form-item label="幂等键">
        <el-input v-model="adjustForm.idemKey" style="width: 260px" />
      </el-form-item>
      <el-form-item>
        <el-button link type="primary" @click="newIdemKey">重新生成</el-button>
      </el-form-item>
      <el-form-item>
        <el-button type="primary" :loading="adjusting" :disabled="!searchForm.userId">
          提交调整
        </el-button>
      </el-form-item>
    </el-form>

    <div v-if="balance !== null" class="stat-row">
      <div class="stat">
        <p class="stat-label">Shy友</p>
        <p class="stat-value-small">
          {{ user ? `${user.displayName}（@${user.username}）` : searchForm.userId }}
        </p>
      </div>
      <div class="stat">
        <p class="stat-label">光点余额</p>
        <p class="stat-value">{{ balance }}</p>
      </div>
    </div>

    <el-table v-loading="loading" :data="items" empty-text="查询后展示流水。">
      <el-table-column label="时间" min-width="140">
        <template #default="{ row }">{{ formatTime(row.createdAt) }}</template>
      </el-table-column>
      <el-table-column label="应用" min-width="120">
        <template #default="{ row }">
          <span class="mono">{{ row.appId || '—' }}</span>
        </template>
      </el-table-column>
      <el-table-column label="来源" min-width="110">
        <template #default="{ row }">{{ sourceLabel(row as PointTransaction) }}</template>
      </el-table-column>
      <el-table-column label="变动" width="110">
        <template #default="{ row }">
          <span :class="row.delta > 0 ? 'delta-in' : 'delta-out'">
            {{ row.delta > 0 ? `+${row.delta}` : row.delta }}
          </span>
        </template>
      </el-table-column>
      <el-table-column label="余额" width="100">
        <template #default="{ row }">{{ row.balanceAfter }}</template>
      </el-table-column>
      <el-table-column label="说明" min-width="160">
        <template #default="{ row }">
          <span class="muted small">{{ row.note || '—' }}</span>
        </template>
      </el-table-column>
    </el-table>

    <el-pagination
      v-model:current-page="page"
      class="admin-pager"
      layout="total, prev, pager, next"
      :page-size="pageSize"
      :total="total"
      @current-change="load"
    />
  </section>
</template>

<style scoped>
.stat-value-small {
  font-size: 16px;
}

.delta-in {
  color: var(--color-jade);
  font-weight: 600;
}

.delta-out {
  color: var(--color-reef);
  font-weight: 600;
}
</style>
