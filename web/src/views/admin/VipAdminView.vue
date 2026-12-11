<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { vipAdminApi, type VipPlanInput } from '@/api/vipAdmin'
import { ApiError } from '@/api/http'
import type { AdminVipPlan, AdminVipSubscription } from '@/api/types'

// ---- plans ----
const plans = ref<AdminVipPlan[]>([])
const plansLoading = ref(false)
const planFormOpen = ref(false)
const planEditing = ref('')
const planForm = reactive<VipPlanInput>({
  name: '',
  level: 1,
  description: '',
  durationDays: 30,
  priceCents: 0,
  currency: 'CNY',
  benefits: { pointsMultiplier: 1, dailyCheckinBonus: 0 },
  appEntitlements: {},
  active: true,
  sort: 0,
})

// ---- subscriptions ----
const subscriptions = ref<AdminVipSubscription[]>([])
const subTotal = ref(0)
const subPage = ref(1)
const subPageSize = 20
const subQuery = reactive({ userId: '', status: '' })
const subsLoading = ref(false)
const grantForm = reactive({ userId: '', planId: '', days: undefined as number | undefined })
const granting = ref(false)

function benefitsText(plan: AdminVipPlan): string {
  return plan.benefits && plan.benefits !== '{}' ? plan.benefits : '—'
}

function formatDay(value: string): string {
  return new Intl.DateTimeFormat('zh-CN', { dateStyle: 'short' }).format(new Date(value))
}

async function loadPlans() {
  plansLoading.value = true
  try {
    plans.value = await vipAdminApi.listPlans()
  } catch (err) {
    ElMessage.error(err instanceof ApiError ? err.message : '套餐加载失败。')
  } finally {
    plansLoading.value = false
  }
}

function openCreate() {
  planEditing.value = ''
  Object.assign(planForm, {
    id: '',
    name: '',
    level: 1,
    description: '',
    durationDays: 30,
    priceCents: 0,
    currency: 'CNY',
    benefits: { pointsMultiplier: 1, dailyCheckinBonus: 0 },
    appEntitlements: {},
    active: true,
    sort: 0,
  })
  planFormOpen.value = true
}

function openEdit(plan: AdminVipPlan) {
  planEditing.value = plan.id
  Object.assign(planForm, {
    id: plan.id,
    name: plan.name,
    level: plan.level,
    description: plan.description ?? '',
    durationDays: plan.durationDays,
    priceCents: plan.priceCents,
    currency: plan.currency,
    benefits: safeParse(plan.benefits),
    appEntitlements: safeParse(plan.appEntitlements),
    active: plan.active,
    sort: plan.sort,
  })
  planFormOpen.value = true
}

function safeParse(json: string): Record<string, unknown> {
  try {
    const parsed = JSON.parse(json) as unknown
    return parsed && typeof parsed === 'object' ? (parsed as Record<string, unknown>) : {}
  } catch {
    return {}
  }
}

async function savePlan() {
  if (!planForm.name.trim()) {
    ElMessage.warning('请填写套餐名称。')
    return
  }
  try {
    if (planEditing.value) {
      await vipAdminApi.updatePlan(planEditing.value, planForm)
      ElMessage.success('套餐已更新。')
    } else {
      await vipAdminApi.createPlan(planForm)
      ElMessage.success('套餐已创建。')
    }
    planFormOpen.value = false
    await loadPlans()
  } catch (err) {
    ElMessage.error(err instanceof ApiError ? err.message : '套餐保存失败。')
  }
}

async function togglePlan(plan: AdminVipPlan) {
  try {
    await vipAdminApi.updatePlan(plan.id, { name: plan.name, active: !plan.active })
    await loadPlans()
  } catch (err) {
    ElMessage.error(err instanceof ApiError ? err.message : '操作失败。')
  }
}

async function loadSubscriptions() {
  subsLoading.value = true
  try {
    const result = await vipAdminApi.listSubscriptions(
      subQuery.userId,
      subQuery.status,
      subPage.value,
      subPageSize,
    )
    subscriptions.value = result.items
    subTotal.value = result.total
  } catch (err) {
    ElMessage.error(err instanceof ApiError ? err.message : '订阅加载失败。')
  } finally {
    subsLoading.value = false
  }
}

async function grant() {
  if (!grantForm.userId.trim() || !grantForm.planId) {
    ElMessage.warning('选择用户和套餐。')
    return
  }
  granting.value = true
  try {
    await vipAdminApi.grant({
      userId: grantForm.userId.trim(),
      planId: grantForm.planId,
      days: grantForm.days,
    })
    ElMessage.success('已授予 / 延长。')
    subPage.value = 1
    await loadSubscriptions()
  } catch (err) {
    ElMessage.error(err instanceof ApiError ? err.message : '授予失败。')
  } finally {
    granting.value = false
  }
}

async function cancelSubscription(subscription: AdminVipSubscription) {
  try {
    await ElMessageBox.confirm(
      `取消「${subscription.planName}」订阅（${subscription.userId.slice(0, 8)}…）？立即失效并撤销 VIP 应用角色。`,
      '取消订阅',
      { type: 'warning' },
    )
  } catch {
    return
  }
  try {
    await vipAdminApi.cancel(subscription.id)
    await loadSubscriptions()
  } catch (err) {
    ElMessage.error(err instanceof ApiError ? err.message : '取消失败。')
  }
}

onMounted(() => {
  void loadPlans()
  void loadSubscriptions()
})
</script>

<template>
  <section>
    <h1 class="admin-page-title">Shine 会员</h1>
    <p class="form-sub">套餐与订阅管理；购买/支付在 S5 接入，当前为授予制。</p>

    <!-- plans -->
    <div class="block-head">
      <h2 class="block-title">套餐</h2>
      <el-button type="primary" @click="openCreate">新建套餐</el-button>
    </div>

    <el-table v-loading="plansLoading" :data="plans" empty-text="还没有套餐。">
      <el-table-column label="套餐" min-width="150">
        <template #default="{ row }">
          <strong>{{ row.name }}</strong>
          <span class="mono muted" style="margin-left: 6px">{{ row.id }}</span>
        </template>
      </el-table-column>
      <el-table-column prop="level" label="等级" width="80" />
      <el-table-column label="时长" width="90">
        <template #default="{ row }">{{ row.durationDays }} 天</template>
      </el-table-column>
      <el-table-column label="售价" width="110">
        <template #default="{ row }">
          {{ row.priceCents > 0 ? `${(row.priceCents / 100).toFixed(2)} ${row.currency}` : '仅授予' }}
        </template>
      </el-table-column>
      <el-table-column label="权益" min-width="220">
        <template #default="{ row }">
          <span class="mono small">{{ benefitsText(row as AdminVipPlan) }}</span>
        </template>
      </el-table-column>
      <el-table-column label="状态" width="90">
        <template #default="{ row }">
          <el-tag size="small" :type="row.active ? 'success' : 'info'">
            {{ row.active ? '启用' : '停用' }}
          </el-tag>
        </template>
      </el-table-column>
      <el-table-column label="操作" width="150" fixed="right">
        <template #default="{ row }">
          <el-button size="small" @click="openEdit(row as AdminVipPlan)">编辑</el-button>
          <el-button size="small" @click="togglePlan(row as AdminVipPlan)">
            {{ row.active ? '停用' : '启用' }}
          </el-button>
        </template>
      </el-table-column>
    </el-table>

    <!-- subscriptions -->
    <div class="block-head">
      <h2 class="block-title">订阅</h2>
    </div>

    <el-form inline class="admin-toolbar" @submit.prevent="grant">
      <el-form-item label="用户 ID" required>
        <el-input v-model="grantForm.userId" style="width: 280px" placeholder="users.id（UUID）" />
      </el-form-item>
      <el-form-item label="套餐" required>
        <el-select v-model="grantForm.planId" style="width: 180px">
          <el-option
            v-for="plan in plans.filter((p) => p.active)"
            :key="plan.id"
            :label="plan.name"
            :value="plan.id"
          />
        </el-select>
      </el-form-item>
      <el-form-item label="天数（留空用套餐默认）">
        <el-input-number v-model="grantForm.days" :min="1" :max="3650" style="width: 150px" />
      </el-form-item>
      <el-form-item>
        <el-button type="primary" :loading="granting" @click="grant">授予 / 延长</el-button>
      </el-form-item>
    </el-form>

    <el-form inline class="admin-toolbar">
      <el-form-item label="筛选用户">
        <el-input v-model="subQuery.userId" style="width: 240px" clearable />
      </el-form-item>
      <el-form-item label="状态">
        <el-select v-model="subQuery.status" style="width: 130px" clearable>
          <el-option label="ACTIVE" value="ACTIVE" />
          <el-option label="EXPIRED" value="EXPIRED" />
          <el-option label="CANCELLED" value="CANCELLED" />
        </el-select>
      </el-form-item>
      <el-form-item>
        <el-button @click="subPage = 1; loadSubscriptions()">筛选</el-button>
      </el-form-item>
    </el-form>

    <el-table v-loading="subsLoading" :data="subscriptions" empty-text="还没有订阅记录。">
      <el-table-column label="用户" min-width="140">
        <template #default="{ row }">
          <span class="mono">{{ row.userId.slice(0, 8) }}…</span>
        </template>
      </el-table-column>
      <el-table-column prop="planName" label="套餐" min-width="120" />
      <el-table-column prop="source" label="来源" width="100" />
      <el-table-column label="状态" width="110">
        <template #default="{ row }">
          <el-tag
            size="small"
            :type="row.status === 'ACTIVE' ? 'success' : row.status === 'CANCELLED' ? 'danger' : 'info'"
          >
            {{ row.status }}
          </el-tag>
        </template>
      </el-table-column>
      <el-table-column label="到期" width="110">
        <template #default="{ row }">{{ formatDay(row.expiresAt) }}</template>
      </el-table-column>
      <el-table-column label="操作" width="100" fixed="right">
        <template #default="{ row }">
          <el-button
            v-if="row.status === 'ACTIVE'"
            size="small"
            type="danger"
            plain
            @click="cancelSubscription(row as AdminVipSubscription)"
          >
            取消
          </el-button>
        </template>
      </el-table-column>
    </el-table>

    <el-pagination
      v-model:current-page="subPage"
      class="admin-pager"
      layout="total, prev, pager, next"
      :page-size="subPageSize"
      :total="subTotal"
      @current-change="loadSubscriptions"
    />

    <!-- plan editor -->
    <el-dialog v-model="planFormOpen" :title="planEditing ? '编辑套餐' : '新建套餐'" width="560px">
      <el-form label-position="top">
        <el-form-item label="编码（留空自动生成）">
          <el-input v-model="planForm.id" :disabled="!!planEditing" maxlength="32" />
        </el-form-item>
        <el-form-item label="名称" required>
          <el-input v-model="planForm.name" maxlength="64" />
        </el-form-item>
        <el-form-item label="等级">
          <el-input-number v-model="planForm.level" :min="0" :max="1000" />
        </el-form-item>
        <el-form-item label="默认时长（天）">
          <el-input-number v-model="planForm.durationDays" :min="1" :max="3650" />
        </el-form-item>
        <el-form-item label="售价（分；0 = 仅授予）">
          <el-input-number v-model="planForm.priceCents" :min="0" :step="100" />
        </el-form-item>
        <el-form-item label="权益 JSON">
          <el-input
            :model-value="JSON.stringify(planForm.benefits, null, 2)"
            type="textarea"
            :rows="4"
            @update:model-value="planForm.benefits = safeParse($event)"
          />
        </el-form-item>
        <el-form-item label='按应用权益 JSON（{"appId":{"role":"pro"}}）'>
          <el-input
            :model-value="JSON.stringify(planForm.appEntitlements, null, 2)"
            type="textarea"
            :rows="3"
            @update:model-value="planForm.appEntitlements = safeParse($event)"
          />
        </el-form-item>
        <el-form-item label="启用">
          <el-switch v-model="planForm.active" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="planFormOpen = false">取消</el-button>
        <el-button type="primary" @click="savePlan">保存</el-button>
      </template>
    </el-dialog>
  </section>
</template>

<style scoped>
.block-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-top: var(--space-6);
}

.block-title {
  font-size: 18px;
  font-weight: 600;
}
</style>
