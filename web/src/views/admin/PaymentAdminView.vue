<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { paymentsApi, type VipOrder } from '@/api/payments'
import { ApiError } from '@/api/http'
import type { PageResponse } from '@/api/types'

const orders = ref<VipOrder[]>([])
const total = ref(0)
const page = ref(1)
const loading = ref(false)
const filter = reactive({ userId: '', status: '' })
const refundOpen = ref(false)
const refundOrder = ref<VipOrder | null>(null)
const refundForm = reactive({ amountCents: 0, reason: '' })

const STATUS_TYPES: Record<string, 'info' | 'success' | 'warning'> = {
  CREATED: 'info',
  PAID: 'success',
  CLOSED: 'warning',
  REFUNDING: 'warning',
  PARTIALLY_REFUNDED: 'warning',
  REFUNDED: 'info',
}

function formatTime(value: string | null): string {
  return value
    ? new Intl.DateTimeFormat('zh-CN', { dateStyle: 'short', timeStyle: 'short' }).format(new Date(value))
    : '—'
}

async function load() {
  loading.value = true
  try {
    const result = await paymentsApi.adminOrders(filter.userId, filter.status, page.value, 20)
    const typed = result as PageResponse<VipOrder>
    orders.value = typed.items
    total.value = typed.total
  } catch (err) {
    ElMessage.error(err instanceof ApiError ? err.message : '订单加载失败。')
  } finally {
    loading.value = false
  }
}

function openRefund(order: VipOrder) {
  refundOrder.value = order
  refundForm.amountCents = order.amountCents
  refundForm.reason = ''
  refundOpen.value = true
}

async function submitRefund() {
  if (!refundOrder.value || !refundForm.reason.trim() || refundForm.amountCents <= 0) {
    ElMessage.warning('填写退款金额和原因。')
    return
  }
  try {
    await ElMessageBox.confirm(
      `对订单 ${refundOrder.value.orderNo} 发起 ${(refundForm.amountCents / 100).toFixed(2)} ${refundOrder.value.currency} 退款？`,
      '发起退款',
      { type: 'warning' },
    )
  } catch {
    return
  }
  try {
    await paymentsApi.createRefund(refundOrder.value.id, {
      amountCents: refundForm.amountCents,
      reason: refundForm.reason.trim(),
    })
    ElMessage.success('退款单已创建，等待渠道异步确认。')
    refundOpen.value = false
    await load()
  } catch (err) {
    ElMessage.error(err instanceof ApiError ? err.message : '退款失败。')
  }
}

onMounted(load)
</script>

<template>
  <section>
    <h1 class="admin-page-title">订单</h1>
    <p class="form-sub">VIP 购买订单与退款；渠道资质配置后生效。</p>

    <el-form inline class="admin-toolbar">
      <el-form-item label="用户 ID">
        <el-input v-model="filter.userId" style="width: 260px" clearable />
      </el-form-item>
      <el-form-item label="状态">
        <el-select v-model="filter.status" style="width: 180px" clearable>
          <el-option v-for="s in Object.keys(STATUS_TYPES)" :key="s" :label="s" :value="s" />
        </el-select>
      </el-form-item>
      <el-form-item>
        <el-button @click="page = 1; load()">筛选</el-button>
      </el-form-item>
    </el-form>

    <el-table v-loading="loading" :data="orders" empty-text="还没有订单。">
      <el-table-column label="订单号" min-width="200">
        <template #default="{ row }">
          <span class="mono">{{ row.orderNo }}</span>
        </template>
      </el-table-column>
      <el-table-column label="用户" width="110">
        <template #default="{ row }">
          <span class="mono">{{ row.userId.slice(0, 8) }}…</span>
        </template>
      </el-table-column>
      <el-table-column prop="planId" label="套餐" min-width="110" />
      <el-table-column label="金额" width="120">
        <template #default="{ row }">
          {{ (row.amountCents / 100).toFixed(2) }} {{ row.currency }}
        </template>
      </el-table-column>
      <el-table-column prop="channel" label="渠道" width="90" />
      <el-table-column label="状态" width="150">
        <template #default="{ row }">
          <el-tag size="small" :type="STATUS_TYPES[row.status] ?? 'info'">{{ row.status }}</el-tag>
        </template>
      </el-table-column>
      <el-table-column label="支付时间" width="140">
        <template #default="{ row }">{{ formatTime(row.paidAt) }}</template>
      </el-table-column>
      <el-table-column label="操作" width="110" fixed="right">
        <template #default="{ row }">
          <el-button
            v-if="row.status === 'PAID' || row.status === 'PARTIALLY_REFUNDED'"
            size="small"
            type="danger"
            plain
            @click="openRefund(row as VipOrder)"
          >
            退款
          </el-button>
        </template>
      </el-table-column>
    </el-table>

    <el-pagination
      v-model:current-page="page"
      class="admin-pager"
      layout="total, prev, pager, next"
      :page-size="20"
      :total="total"
      @current-change="load"
    />

    <el-dialog v-model="refundOpen" title="发起退款" width="420px">
      <el-form label-position="top">
        <el-form-item label="退款金额（分）">
          <el-input-number v-model="refundForm.amountCents" :min="1" :step="100" />
        </el-form-item>
        <el-form-item label="原因" required>
          <el-input v-model="refundForm.reason" maxlength="255" />
        </el-form-item>
        <p class="field-hint">部分退款默认不取消订阅；全额退款会取消 PAYMENT 来源订阅。</p>
      </el-form>
      <template #footer>
        <el-button @click="refundOpen = false">取消</el-button>
        <el-button type="primary" @click="submitRefund">提交</el-button>
      </template>
    </el-dialog>
  </section>
</template>
