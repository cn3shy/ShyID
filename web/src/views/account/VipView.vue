<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { ElMessage } from 'element-plus'
import AccountLayout from '@/layouts/AccountLayout.vue'
import { vipApi } from '@/api/vip'
import { paymentsApi, type VipOrder } from '@/api/payments'
import { ApiError } from '@/api/http'
import type { AppEntitlement, VipStatus } from '@/api/types'

const vip = ref<VipStatus | null>(null)
const apps = ref<AppEntitlement[]>([])
const loading = ref(false)
const purchasable = ref<Array<{ id: string; name: string; level: number; durationDays: number;
  priceCents: number; currency: string; description: string | null }>>([])
const orders = ref<VipOrder[]>([])
const buyOpen = ref(false)
const payOpen = ref(false)
const payParams = ref('')
const buying = ref(false)

async function buy(planId: string) {
  buying.value = true
  try {
    const order = await paymentsApi.createOrder({ planId, channel: 'WECHAT' })
    payParams.value = order.payParams
    buyOpen.value = false
    payOpen.value = true
    orders.value = await paymentsApi.myOrders()
  } catch (err) {
    ElMessage.error(err instanceof ApiError ? err.message : '下单失败。')
  } finally {
    buying.value = false
  }
}

const benefits = computed<Record<string, unknown>>(() => {
  if (!vip.value?.benefits) {
    return {}
  }
  try {
    return JSON.parse(vip.value.benefits) as Record<string, unknown>
  } catch {
    return {}
  }
})

const BENEFIT_LABELS: Array<{ key: string; label: string; format: (v: unknown) => string }> = [
  { key: 'pointsMultiplier', label: '光点倍率', format: (v) => `${v}×` },
  { key: 'dailyCheckinBonus', label: '每日签到加成', format: (v) => `+${v} 光点` },
  { key: 'badge', label: '会员徽章', format: (v) => String(v) },
  { key: 'supportLevel', label: '支持优先级', format: (v) => String(v) },
]

const visibleBenefits = computed(() =>
  BENEFIT_LABELS.filter((entry) => benefits.value[entry.key] !== undefined).map((entry) => ({
    label: entry.label,
    value: entry.format(benefits.value[entry.key]),
  })),
)

function formatDay(value: string | null): string {
  if (!value) {
    return '—'
  }
  return new Intl.DateTimeFormat('zh-CN', { dateStyle: 'long' }).format(new Date(value))
}

onMounted(async () => {
  loading.value = true
  const entitlements = vipApi.myEntitlements()
    .then((result) => {
      vip.value = result.vip
      apps.value = result.apps
    })
    .catch((err) => {
      ElMessage.error(err instanceof ApiError ? err.message : '会员信息加载失败。')
    })
  try {
    [purchasable.value, orders.value] = await Promise.all([
      vipApi.purchasablePlans(),
      paymentsApi.myOrders(),
    ])
  } catch {
    // 订单/套餐加载失败不影响主信息
  }
  await entitlements
  loading.value = false
})
</script>

<template>
  <AccountLayout>
    <section v-loading="loading">
      <section class="identity-band vip-head">
        <div>
          <h1>Shine 会员</h1>
          <p class="form-sub">会员通过管理员授予或充值获得；到期后自动回到免费档。</p>
        </div>
        <el-tag v-if="vip?.active" type="success" size="large" effect="dark">
          {{ vip.planName }} · Lv.{{ vip.level }}
        </el-tag>
        <el-tag v-else type="info" size="large" effect="plain">免费档</el-tag>
      </section>

      <section v-if="vip?.active" class="page-card vip-detail">
        <div class="vip-meta">
          <div>
            <p class="stat-label">生效套餐</p>
            <p class="stat-value-small">{{ vip.planName }}</p>
          </div>
          <div>
            <p class="stat-label">开始时间</p>
            <p class="stat-value-small">{{ formatDay(vip.startedAt) }}</p>
          </div>
          <div>
            <p class="stat-label">到期时间</p>
            <p class="stat-value-small">{{ formatDay(vip.expiresAt) }}</p>
          </div>
        </div>

        <template v-if="visibleBenefits.length">
          <h2 class="section-title">全局权益</h2>
          <ul class="benefit-list">
            <li v-for="item in visibleBenefits" :key="item.label">
              <span class="muted">{{ item.label }}</span>
              <strong>{{ item.value }}</strong>
            </li>
          </ul>
        </template>

        <template v-if="apps.length">
          <h2 class="section-title">Shy港权益</h2>
          <el-table :data="apps" empty-text="当前套餐没有按应用权益。">
            <el-table-column label="应用" min-width="140">
              <template #default="{ row }">
                <span class="mono">{{ row.appId }}</span>
              </template>
            </el-table-column>
            <el-table-column prop="role" label="应用角色" width="140" />
          </el-table>
        </template>

        <p class="muted small" style="margin-top: 24px">
          续费 / 升级通道在 S5 支付切片接入；当前可联系站长授予或延长。
        </p>
      </section>

      <section v-else class="page-card vip-empty">
        <el-empty description="还没有 Shine 会员。会员权益：光点倍率、每日签到加成、Shy港应用角色等。">
          <el-button v-if="purchasable.length" type="primary" @click="buyOpen = true">
            充值购买
          </el-button>
          <el-button v-else type="primary" disabled>暂未开放购买</el-button>
        </el-empty>
      </section>

      <section v-if="purchasable.length" class="purchase-block">
        <h2 class="section-title">充值购买</h2>
        <div class="plan-grid">
          <article v-for="plan in purchasable" :key="plan.id" class="page-card plan-card">
            <div class="plan-top">
              <h3>{{ plan.name }}</h3>
              <el-tag size="small" effect="plain">Lv.{{ plan.level }}</el-tag>
            </div>
            <p class="plan-price">
              ¥{{ (plan.priceCents / 100).toFixed(0) }}
              <span>/ {{ plan.durationDays }} 天</span>
            </p>
            <p class="muted small plan-description">{{ plan.description || 'Shine 会员权益。' }}</p>
            <el-button type="primary" :loading="buying" @click="buy(plan.id)">立即升级</el-button>
          </article>
        </div>
      </section>

      <section class="page-card orders-block">
        <h2 class="section-title">我的订单</h2>
        <el-table :data="orders" empty-text="还没有购买订单。">
          <el-table-column label="订单号" min-width="180">
            <template #default="{ row }">
              <span class="mono small">{{ row.orderNo }}</span>
            </template>
          </el-table-column>
          <el-table-column prop="planId" label="套餐" min-width="100" />
          <el-table-column label="金额" width="110">
            <template #default="{ row }">
              {{ (row.amountCents / 100).toFixed(2) }} {{ row.currency }}
            </template>
          </el-table-column>
          <el-table-column label="状态" width="130">
            <template #default="{ row }">
              <el-tag size="small" :type="row.status === 'PAID' ? 'success' : 'info'">
                {{ row.status }}
              </el-tag>
            </template>
          </el-table-column>
        </el-table>
      </section>

      <el-dialog v-model="payOpen" title="订单已创建" width="420px">
        <p class="small">按渠道指引完成支付；支付结果由渠道回调确认。</p>
        <p class="mono small pay-params">{{ payParams }}</p>
        <template #footer>
          <el-button @click="payOpen = false">我已完成支付</el-button>
        </template>
      </el-dialog>

      <el-dialog v-model="buyOpen" title="选择套餐" width="520px">
        <el-table :data="purchasable">
          <el-table-column prop="name" label="套餐" min-width="110" />
          <el-table-column label="售价" width="120">
            <template #default="{ row }">
              {{ (row.priceCents / 100).toFixed(2) }} {{ row.currency }}
            </template>
          </el-table-column>
          <el-table-column label="操作" width="90">
            <template #default="{ row }">
              <el-button size="small" type="primary" @click="buy((row as { id: string }).id)">购买</el-button>
            </template>
          </el-table-column>
        </el-table>
      </el-dialog>
    </section>
  </AccountLayout>
</template>

<style scoped>
.vip-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--space-4);
}

.vip-detail,
.vip-empty,
.orders-block {
  margin-top: var(--space-4);
}

.vip-meta {
  display: flex;
  flex-wrap: wrap;
  gap: var(--space-6);
  padding: var(--space-4) 0;
  border-bottom: 1px solid var(--color-line);
}

.plan-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: var(--space-4);
}

.plan-card {
  display: flex;
  flex-direction: column;
  gap: var(--space-3);
}

.plan-top {
  display: flex;
  align-items: center;
  justify-content: space-between;
}

.plan-top h3 {
  font-size: 20px;
  font-weight: 600;
}

.plan-price {
  font-family: var(--font-display);
  font-size: 36px;
  line-height: 1;
  color: var(--color-beacon);
}

.plan-price span {
  color: var(--color-silt);
  font-size: 14px;
}

.plan-description {
  min-height: 42px;
}

.plan-card .el-button {
  margin-top: auto;
}

.stat-value-small {
  font-size: 15px;
}

.benefit-list {
  margin: var(--space-3) 0 0;
  padding: 0;
  list-style: none;
}

.benefit-list li {
  display: flex;
  align-items: center;
  justify-content: space-between;
  max-width: 420px;
  padding: var(--space-2) 0;
  border-bottom: 1px dashed var(--color-line);
}

.vip-empty {
  padding-top: var(--space-6);
}

.purchase-block,
.orders-block {
  margin-top: var(--space-4);
}

.pay-params {
  word-break: break-all;
  padding: var(--space-2);
  border: 1px solid var(--color-line);
}

@media (max-width: 720px) {
  .vip-head {
    flex-direction: column;
    align-items: stretch;
  }

  .vip-meta {
    display: grid;
    gap: var(--space-3);
  }

  .plan-grid {
    grid-template-columns: 1fr;
  }
}
</style>
