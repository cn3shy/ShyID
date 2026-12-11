<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { cardAdminApi, type CardBatch } from '@/api/cardAdmin'
import { ApiError } from '@/api/http'
import type { Card, PageResponse } from '@/api/types'

const batches = ref<CardBatch[]>([])
const batchesLoading = ref(false)
const cards = ref<Card[]>([])
const cardsTotal = ref(0)
const cardsPage = ref(1)
const cardsLoading = ref(false)
const cardsFilter = reactive({ batchId: null as number | null, status: '' })
const createOpen = ref(false)
const creating = ref(false)
const createForm = reactive({
  type: 'POINTS',
  pointsAmount: 100,
  planId: '',
  durationDays: undefined as number | undefined,
  quantity: 10,
  expiresAt: '',
  note: '',
  idemKey: '',
})
const createdCodes = ref<string[]>([])
const createdBatchNo = ref('')
const plans = ref<Array<{ id: string; name: string }>>([])

async function loadBatches() {
  batchesLoading.value = true
  try {
    batches.value = await cardAdminApi.listBatches()
  } catch (err) {
    ElMessage.error(err instanceof ApiError ? err.message : '批次加载失败。')
  } finally {
    batchesLoading.value = false
  }
}

async function loadCards() {
  cardsLoading.value = true
  try {
    const result = await cardAdminApi.listCards(
      cardsFilter.batchId, cardsFilter.status, cardsPage.value, 20,
    ) as PageResponse<Card>
    cards.value = result.items
    cardsTotal.value = result.total
  } catch (err) {
    ElMessage.error(err instanceof ApiError ? err.message : '卡密加载失败。')
  } finally {
    cardsLoading.value = false
  }
}

function openCreate() {
  createForm.idemKey = crypto.randomUUID()
  createOpen.value = true
}

async function create() {
  if (!createForm.idemKey) createForm.idemKey = crypto.randomUUID()
  creating.value = true
  try {
    const batch = await cardAdminApi.createBatch({
      type: createForm.type,
      pointsAmount: createForm.type === 'POINTS' ? createForm.pointsAmount : undefined,
      planId: createForm.type === 'VIP' ? createForm.planId : undefined,
      durationDays: createForm.type === 'VIP' ? createForm.durationDays : undefined,
      quantity: createForm.quantity,
      expiresAt: createForm.expiresAt || undefined,
      note: createForm.note || undefined,
    }, createForm.idemKey)
    ElMessage.success('批次已生成，明文只显示这一次。')
    createdCodes.value = batch.codes ?? []
    createdBatchNo.value = batch.batchNo
    createOpen.value = false
    await loadBatches()
  } catch (err) {
    ElMessage.error(err instanceof ApiError ? err.message : '生成失败。')
  } finally {
    creating.value = false
  }
}

async function disableBatch(batch: CardBatch) {
  try {
    await ElMessageBox.confirm(`作废批次 ${batch.batchNo} 中全部未使用卡密？`, '作废批次', {
      type: 'warning',
    })
  } catch {
    return
  }
  try {
    await cardAdminApi.disableBatch(batch.id)
    await loadBatches()
  } catch (err) {
    ElMessage.error(err instanceof ApiError ? err.message : '作废失败。')
  }
}

async function disableCard(card: Card) {
  try {
    await cardAdminApi.disableCard(card.id)
    await loadCards()
  } catch (err) {
    ElMessage.error(err instanceof ApiError ? err.message : '作废失败。')
  }
}

function formatDay(value: string | null): string {
  return value ? new Intl.DateTimeFormat('zh-CN', { dateStyle: 'short' }).format(new Date(value)) : '—'
}

function downloadCsv() {
  const blob = new Blob([createdCodes.value.join('\n')], { type: 'text/csv' })
  const url = URL.createObjectURL(blob)
  const link = document.createElement('a')
  link.href = url
  link.download = `cards-${createdBatchNo.value}.csv`
  link.click()
  URL.revokeObjectURL(url)
}

onMounted(() => {
  void loadBatches()
  void loadCards()
})
</script>

<template>
  <section>
    <h1 class="admin-page-title">卡密</h1>
    <p class="form-sub">批量生成光点卡 / 会员卡；明文只在生成时返回一次，库里只存哈希。</p>

    <div class="block-head">
      <h2 class="block-title">批次</h2>
      <el-button type="primary" @click="openCreate">生成批次</el-button>
    </div>

    <el-table v-loading="batchesLoading" :data="batches" empty-text="还没有卡密批次。">
      <el-table-column label="批次" min-width="170">
        <template #default="{ row }">
          <span class="mono">{{ row.batchNo }}</span>
        </template>
      </el-table-column>
      <el-table-column label="类型" width="90">
        <template #default="{ row }">
          {{ row.type === 'POINTS' ? `光点 ${row.pointsAmount}` : `会员 ${row.planId ?? ''}` }}
        </template>
      </el-table-column>
      <el-table-column label="数量" width="80" prop="quantity" />
      <el-table-column label="状态统计" min-width="200">
        <template #default="{ row }">
          可用 {{ row.active }} / 已兑 {{ row.redeemed }} / 作废 {{ row.disabled }} / 过期 {{ row.expired }}
        </template>
      </el-table-column>
      <el-table-column label="有效期" width="100">
        <template #default="{ row }">{{ formatDay(row.expiresAt) }}</template>
      </el-table-column>
      <el-table-column label="操作" width="120" fixed="right">
        <template #default="{ row }">
          <el-button
            size="small"
            type="danger"
            plain
            @click="disableBatch(row as CardBatch)"
          >
            作废批次
          </el-button>
        </template>
      </el-table-column>
    </el-table>

    <div class="block-head">
      <h2 class="block-title">卡密</h2>
    </div>
    <el-form inline class="admin-toolbar">
      <el-form-item label="批次">
        <el-select v-model="cardsFilter.batchId" style="width: 220px" clearable>
          <el-option v-for="b in batches" :key="b.id" :label="b.batchNo" :value="b.id" />
        </el-select>
      </el-form-item>
      <el-form-item label="状态">
        <el-select v-model="cardsFilter.status" style="width: 130px" clearable>
          <el-option label="ACTIVE" value="ACTIVE" />
          <el-option label="REDEEMED" value="REDEEMED" />
          <el-option label="DISABLED" value="DISABLED" />
          <el-option label="EXPIRED" value="EXPIRED" />
        </el-select>
      </el-form-item>
      <el-form-item>
        <el-button @click="cardsPage = 1; loadCards()">筛选</el-button>
      </el-form-item>
    </el-form>

    <el-table v-loading="cardsLoading" :data="cards" empty-text="没有符合条件的卡密。">
      <el-table-column label="ID" width="90" prop="id" />
      <el-table-column label="前缀" width="130">
        <template #default="{ row }">
          <span class="mono">{{ (row as Card).codePrefix ?? '—' }}</span>
        </template>
      </el-table-column>
      <el-table-column prop="type" label="类型" width="90" />
      <el-table-column prop="status" label="状态" width="110" />
      <el-table-column label="有效期" width="110">
        <template #default="{ row }">{{ formatDay((row as Card).expiresAt) }}</template>
      </el-table-column>
      <el-table-column label="兑换时间" width="110">
        <template #default="{ row }">{{ formatDay((row as Card).redeemedAt) }}</template>
      </el-table-column>
      <el-table-column label="操作" width="100" fixed="right">
        <template #default="{ row }">
          <el-button
            v-if="(row as Card).status === 'ACTIVE'"
            size="small"
            type="danger"
            plain
            @click="disableCard(row as Card)"
          >
            作废
          </el-button>
        </template>
      </el-table-column>
    </el-table>

    <el-pagination
      v-model:current-page="cardsPage"
      class="admin-pager"
      layout="total, prev, pager, next"
      :page-size="20"
      :total="cardsTotal"
      @current-change="loadCards"
    />

    <el-dialog v-model="createOpen" title="生成卡密批次" width="480px">
      <el-form label-position="top">
        <el-form-item label="类型">
          <el-radio-group v-model="createForm.type">
            <el-radio-button value="POINTS">光点卡</el-radio-button>
            <el-radio-button value="VIP">会员卡</el-radio-button>
          </el-radio-group>
        </el-form-item>
        <el-form-item v-if="createForm.type === 'POINTS'" label="光点面额">
          <el-input-number v-model="createForm.pointsAmount" :min="1" :max="1000000" :step="10" />
        </el-form-item>
        <template v-else>
          <el-form-item label="套餐 ID">
            <el-input v-model="createForm.planId" placeholder="vip_plans.id" />
          </el-form-item>
          <el-form-item label="时长（天，留空用套餐默认）">
            <el-input-number v-model="createForm.durationDays" :min="1" :max="3650" />
          </el-form-item>
        </template>
        <el-form-item label="数量（1–1000）">
          <el-input-number v-model="createForm.quantity" :min="1" :max="1000" />
        </el-form-item>
        <el-form-item label="有效期（ISO，可空）">
          <el-input v-model="createForm.expiresAt" placeholder="2027-12-31T00:00:00Z" />
        </el-form-item>
        <el-form-item label="备注">
          <el-input v-model="createForm.note" maxlength="255" />
        </el-form-item>
        <p class="field-hint mono">幂等键：{{ createForm.idemKey }}</p>
      </el-form>
      <template #footer>
        <el-button @click="createOpen = false">取消</el-button>
        <el-button type="primary" :loading="creating" @click="create">生成</el-button>
      </template>
    </el-dialog>

    <el-dialog :model-value="createdCodes.length > 0" title="卡密明文（只显示一次）" width="520px"
      @update:model-value="createdCodes = []">
      <p class="muted small">批次 {{ createdBatchNo }} · {{ createdCodes.length }} 张。请立即下载 CSV。</p>
      <div class="codes-box">
        <code v-for="code in createdCodes" :key="code" class="mono">{{ code }}</code>
      </div>
      <template #footer>
        <el-button @click="downloadCsv">下载 CSV</el-button>
        <el-button type="primary" @click="createdCodes = []">我已保存</el-button>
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

.codes-box {
  max-height: 260px;
  overflow: auto;
  padding: var(--space-3);
  border: 1px solid var(--color-line);
}

.codes-box code {
  display: block;
  padding: 2px 0;
}
</style>
