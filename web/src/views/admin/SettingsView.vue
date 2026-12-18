<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { ElMessage } from 'element-plus'
import PageHeader from '@/components/PageHeader.vue'
import { adminApi } from '@/api/admin'
import { ApiError } from '@/api/http'
import type { RegistrationMode, SettingItem } from '@/api/types'

const registrationModes: Array<{
  value: RegistrationMode
  title: string
  description: string
}> = [
  {
    value: 'OPEN',
    title: '允许自动创建 ShyID',
    description: '第三方身份首次登录时自动创建 ShyID 账号。',
  },
  {
    value: 'INVITE_ONLY',
    title: '仅已有账号',
    description: '第三方身份只能登录已绑定的 ShyID，不自动创建账号。',
  },
  {
    value: 'CLOSED',
    title: '关闭第三方自动注册',
    description: '不使用第三方登录创建新账号。',
  },
]

const loading = ref(false)
const saving = ref(false)
const registrationMode = ref<RegistrationMode>('INVITE_ONLY')
const mfaAdminRequired = ref(false)
const passkeyLoginEnabled = ref(true)
const savedRegistrationMode = ref<RegistrationMode>('INVITE_ONLY')
const savedMfaAdminRequired = ref(false)
const savedPasskeyLoginEnabled = ref(true)
const needsNormalization = ref(false)

const dirty = computed(() =>
  needsNormalization.value
  || registrationMode.value !== savedRegistrationMode.value
  || mfaAdminRequired.value !== savedMfaAdminRequired.value
  || passkeyLoginEnabled.value !== savedPasskeyLoginEnabled.value,
)

function parseJson(valueJson: string | undefined): unknown {
  if (!valueJson) {
    return null
  }
  try {
    return JSON.parse(valueJson)
  } catch {
    return null
  }
}

function applyItems(nextItems: SettingItem[]) {
  let invalidStoredValue = false
  const registrationItem = nextItems.find((item) => item.key === 'registration.mode')
  const registrationValue = parseJson(registrationItem?.valueJson)
  const mode = registrationModes.some((option) => option.value === registrationValue)
    ? registrationValue as RegistrationMode
    : 'INVITE_ONLY'
  if (registrationItem && mode !== registrationValue) {
    invalidStoredValue = true
  }
  registrationMode.value = mode
  savedRegistrationMode.value = mode

  const mfaItem = nextItems.find((item) => item.key === 'mfa.adminRequired')
  const mfaValue = parseJson(mfaItem?.valueJson)
  const mfaEnabled = typeof mfaValue === 'boolean' ? mfaValue : false
  if (mfaItem && typeof mfaValue !== 'boolean') {
    invalidStoredValue = true
  }
  mfaAdminRequired.value = mfaEnabled
  savedMfaAdminRequired.value = mfaEnabled

  const passkeyItem = nextItems.find((item) => item.key === 'passkey.loginEnabled')
  const passkeyValue = parseJson(passkeyItem?.valueJson)
  const passkeyEnabled = typeof passkeyValue === 'boolean' ? passkeyValue : true
  if (passkeyItem && typeof passkeyValue !== 'boolean') {
    invalidStoredValue = true
  }
  passkeyLoginEnabled.value = passkeyEnabled
  savedPasskeyLoginEnabled.value = passkeyEnabled
  needsNormalization.value = invalidStoredValue
}

async function load() {
  loading.value = true
  try {
    applyItems(await adminApi.settings())
  } catch (err) {
    ElMessage.error(err instanceof ApiError ? err.message : '设置加载失败。')
  } finally {
    loading.value = false
  }
}

function reset() {
  registrationMode.value = savedRegistrationMode.value
  mfaAdminRequired.value = savedMfaAdminRequired.value
  passkeyLoginEnabled.value = savedPasskeyLoginEnabled.value
}

async function save() {
  saving.value = true
  try {
    const saved = await adminApi.updateSettings([
      {
        key: 'registration.mode',
        valueJson: JSON.stringify(registrationMode.value),
      },
      {
        key: 'mfa.adminRequired',
        valueJson: JSON.stringify(mfaAdminRequired.value),
      },
      {
        key: 'passkey.loginEnabled',
        valueJson: JSON.stringify(passkeyLoginEnabled.value),
      },
    ])
    applyItems(saved)
    ElMessage.success('设置已保存。')
  } catch (err) {
    ElMessage.error(err instanceof ApiError ? err.message : '设置保存失败。')
  } finally {
    saving.value = false
  }
}

onMounted(load)
</script>

<template>
  <section v-loading="loading">
    <PageHeader title="设置" description="管理第三方注册策略与管理员安全选项。" />

    <el-form class="settings-layout" label-position="top" @submit.prevent="save">
      <el-alert
        v-if="needsNormalization"
        title="检测到旧设置值格式异常，已按安全默认值展示；保存后会写入规范值。"
        type="warning"
        :closable="false"
        show-icon
      />
      <section class="page-card settings-card">
        <div class="setting-row">
          <div class="setting-copy">
            <h2>第三方身份自动注册</h2>
            <p>控制第三方身份首次登录时是否自动创建 ShyID。普通注册流程仍由邀请码单独控制。</p>
          </div>
          <el-select v-model="registrationMode" class="setting-control">
            <el-option
              v-for="option in registrationModes"
              :key="option.value"
              :value="option.value"
              :label="option.title"
            >
              <div class="option-copy">
                <strong>{{ option.title }}</strong>
                <span>{{ option.description }}</span>
              </div>
            </el-option>
          </el-select>
        </div>
        <p class="setting-detail">
          {{ registrationModes.find((option) => option.value === registrationMode)?.description }}
        </p>
      </section>

      <section class="page-card settings-card">
        <div class="setting-row">
          <div class="setting-copy">
            <div class="setting-title">
              <h2>管理员强制 TOTP</h2>
            </div>
            <p>开启后，管理员登录时必须启用 TOTP 两步验证。</p>
          </div>
          <el-switch
            v-model="mfaAdminRequired"
            class="setting-control"
            active-text="开启"
            inactive-text="关闭"
            inline-prompt
          />
        </div>
      </section>

      <section class="page-card settings-card">
        <div class="setting-row">
          <div class="setting-copy">
            <h2>Passkey 登录</h2>
            <p>关闭后，登录页不再显示 Passkey 登录入口，并拒绝 Passkey 登录请求；已添加的 Passkey 仍可在安全中心管理。</p>
          </div>
          <el-switch
            v-model="passkeyLoginEnabled"
            class="setting-control"
            active-text="开启"
            inactive-text="关闭"
            inline-prompt
          />
        </div>
      </section>

      <div class="settings-actions">
        <span v-if="dirty" class="small dirty-hint">有尚未保存的修改</span>
        <el-button :disabled="!dirty || saving" @click="reset">重置</el-button>
        <el-button type="primary" native-type="submit" :loading="saving" :disabled="!dirty">
          保存设置
        </el-button>
      </div>
    </el-form>
  </section>
</template>

<style scoped>
.settings-layout {
  display: flex;
  flex-direction: column;
  gap: var(--space-4);
  max-width: 760px;
  margin-top: var(--space-5);
}

.settings-card {
  padding: 22px;
}

.setting-row {
  display: grid;
  grid-template-columns: minmax(0, 1fr) minmax(190px, 240px);
  gap: 28px;
  align-items: center;
}

.setting-copy h2 {
  margin: 0 0 7px;
  font-size: 16px;
}

.setting-copy p {
  margin: 0;
  color: var(--color-silt);
  font-size: 13px;
  line-height: 1.65;
}

.setting-title {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-bottom: 7px;
}

.setting-title h2 {
  margin: 0;
}

.setting-control {
  width: 100%;
}

.setting-detail {
  margin: 14px 0 0;
  padding-top: 13px;
  border-top: 1px solid var(--color-line);
  color: var(--color-silt);
  font-size: 12px;
}

.option-copy {
  display: flex;
  flex-direction: column;
  gap: 2px;
  padding: 4px 0;
}

.option-copy span {
  color: var(--color-silt);
  font-size: 11px;
  line-height: 1.4;
  white-space: normal;
}

.settings-actions {
  display: flex;
  align-items: center;
  justify-content: flex-end;
  gap: 10px;
}

.dirty-hint {
  margin-right: auto;
  color: var(--color-silt);
}

@media (max-width: 680px) {
  .setting-row {
    grid-template-columns: 1fr;
    gap: 14px;
  }

  .settings-card {
    padding: 18px;
  }
}
</style>
