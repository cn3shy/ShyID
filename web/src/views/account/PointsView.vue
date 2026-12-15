<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { ElMessage } from 'element-plus'
import AccountLayout from '@/layouts/AccountLayout.vue'
import { pointsApi } from '@/api/points'
import { cardsApi } from '@/api/cards'
import { ApiError } from '@/api/http'
import type { Card, PointTransaction } from '@/api/types'

const balance = ref(0)
const items = ref<PointTransaction[]>([])
const total = ref(0)
const page = ref(1)
const pageSize = 20
const loading = ref(false)
const checkingIn = ref(false)
const checkedToday = ref(false)
const redeemCode = ref('')
const redeeming = ref(false)
const myRedemptions = ref<Card[]>([])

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
  loading.value = true
  try {
    const [bal, ledger] = await Promise.all([
      pointsApi.balance(),
      pointsApi.transactions(page.value, pageSize),
    ])
    balance.value = bal.balance
    items.value = ledger.items
    total.value = ledger.total
  } catch (err) {
    ElMessage.error(err instanceof ApiError ? err.message : '光点加载失败。')
  } finally {
    loading.value = false
  }
}

async function checkin() {
  checkingIn.value = true
  try {
    const result = await pointsApi.checkin()
    if (result.checkedIn) {
      ElMessage.success(`亮了一下，+${result.reward} 光点！`)
    } else {
      ElMessage.info('今天已经亮过了，明天再来。')
    }
    checkedToday.value = !result.checkedIn ? true : checkedToday.value
    page.value = 1
    await load()
  } catch (err) {
    ElMessage.error(err instanceof ApiError ? err.message : '签到失败，请稍后再试。')
  } finally {
    checkingIn.value = false
  }
}

async function redeem() {
  if (!redeemCode.value.trim()) {
    ElMessage.warning('输入卡密。')
    return
  }
  redeeming.value = true
  try {
    const result = await cardsApi.redeem(redeemCode.value.trim())
    if (result.type === 'POINTS') {
      ElMessage.success(`兑换成功，+${result.pointsAwarded} 光点！`)
    } else {
      ElMessage.success(`兑换成功，已开通「${result.planName}」会员！`)
    }
    redeemCode.value = ''
    page.value = 1
    await load()
    myRedemptions.value = await cardsApi.myCards()
  } catch (err) {
    ElMessage.error(err instanceof ApiError ? err.message : '兑换失败。')
  } finally {
    redeeming.value = false
  }
}

onMounted(async () => {
  await load()
  try {
    myRedemptions.value = await cardsApi.myCards()
  } catch {
    // 兑换记录加载失败不影响主流程
  }
})
</script>

<template>
  <AccountLayout>
    <section class="identity-band points-head">
      <div>
        <h1>光点罐</h1>
        <p class="form-sub">光点是 ShyID 的通用激励积分。</p>
      </div>
      <div class="points-jar">
        <p class="points-value">{{ balance }}</p>
        <p class="points-label muted small">我的光点罐</p>
      </div>
    </section>

    <section class="page-card checkin-row">
      <div>
        <h2>亮一下</h2>
        <p class="muted small">每日签到领光点；今天亮过了会提示明天再来。</p>
      </div>
      <el-button type="primary" :loading="checkingIn" @click="checkin">
        {{ checkedToday ? '已亮过' : '亮一下' }}
      </el-button>
    </section>

    <section class="page-card checkin-row">
      <div>
        <h2>卡密兑换</h2>
        <p class="muted small">输入卡密，兑换光点或 Shine 会员。</p>
      </div>
      <el-input
        v-model="redeemCode"
        style="max-width: 320px"
        placeholder="卡密（UUID）"
        @keydown.enter.prevent="redeem"
      >
        <template #append>
          <el-button :loading="redeeming" @click="redeem">兑换</el-button>
        </template>
      </el-input>
    </section>

    <section class="page-card">
      <h2 class="section-title">光点流水</h2>
      <el-table
        v-loading="loading"
        :data="items"
        empty-text="还没有光点流水。亮一下或让 Shy港 给你发放光点。"
      >
        <el-table-column label="时间" min-width="140">
          <template #default="{ row }">{{ formatTime(row.createdAt) }}</template>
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
        <el-table-column label="余额" width="110">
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
  </AccountLayout>
</template>

<style scoped>
.points-head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: var(--space-4);
}

.points-jar {
  text-align: right;
}

.points-value {
  font-family: var(--font-display);
  font-size: 44px;
  line-height: 1.1;
  color: var(--color-beacon);
}

.points-label {
  margin-top: 2px;
}

.checkin-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--space-4);
  margin-top: var(--space-4);
}

.checkin-row h2 {
  font-size: 18px;
  font-weight: 600;
}

.delta-in {
  color: var(--color-jade);
  font-weight: 600;
}

.delta-out {
  color: var(--color-reef);
  font-weight: 600;
}

@media (max-width: 720px) {
  .points-head,
  .checkin-row {
    flex-direction: column;
    align-items: stretch;
  }

  .points-jar {
    text-align: left;
  }
}
</style>
