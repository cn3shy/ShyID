<script setup lang="ts">
import { nextTick, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import QRCode from 'qrcode'
import PageHeader from '@/components/PageHeader.vue'
import OtpInput from '@/components/OtpInput.vue'
import { authApi } from '@/api/auth'
import { identityApi, type BoundIdentity } from '@/api/identity'
import { apiUrl } from '@/config'
import { ApiError } from '@/api/http'
import { passkeysApi } from '@/api/passkeys'
import type { PasskeyInfo } from '@/api/types'
import { useAuthStore } from '@/stores/auth'

const auth = useAuthStore()
const mfaEnabled = ref(false)
const mfaLoading = ref(false)
const providers = ref<Array<{ id: string; displayName: string }>>([])
const identities = ref<BoundIdentity[]>([])
const passkeys = ref<PasskeyInfo[]>([])
const passkeyLabel = ref('')
const passkeyLoading = ref(false)
const emailInput = ref('')
const emailSending = ref(false)
const pendingEmail = ref('')

async function submitEmail() {
  if (emailSending.value) {
    return
  }
  const email = emailInput.value.trim()
  if (!email) {
    ElMessage.warning('请输入邮箱地址。')
    return
  }
  if (!/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(email)) {
    ElMessage.warning('请输入有效的邮箱地址。')
    return
  }
  if (
    auth.user?.emailVerified &&
    email.toLowerCase() === (auth.user.email ?? '').toLowerCase()
  ) {
    ElMessage.info('这个邮箱已经验证并绑定到当前账号。')
    return
  }
  emailSending.value = true
  try {
    await authApi.requestEmailVerification(email)
    pendingEmail.value = email
    emailInput.value = ''
    ElMessage.success('验证邮件已发送，请查收。')
  } catch (err) {
    ElMessage.error(err instanceof ApiError ? err.message : '验证邮件发送失败，请稍后再试。')
  } finally {
    emailSending.value = false
  }
}

function bindProvider(providerId: string) {
  window.location.assign(apiUrl(`/api/v1/auth/${providerId}/start?intent=bind`))
}

async function unlink(identityId: number) {
  try {
    await identityApi.unlink(identityId)
    ElMessage.success('已解绑。')
    identities.value = await identityApi.myIdentities()
  } catch (err) {
    ElMessage.error(err instanceof ApiError ? err.message : '解绑失败。')
  }
}

// setup flow state
const setupStep = ref<'idle' | 'scan' | 'recovery'>('idle')
const qrDataUrl = ref('')
const setupSecret = ref('')
const enableCode = ref('')
const enableLoading = ref(false)
const recoveryCodes = ref<string[]>([])
const enableOtpRef = ref<InstanceType<typeof OtpInput> | null>(null)

// disable flow state
const disableForm = reactive({ password: '', code: '' })
const disableLoading = ref(false)
const disableUseRecovery = ref(false)
const disableOtpRef = ref<InstanceType<typeof OtpInput> | null>(null)

const recoveryVisible = ref(false)
const regenerateCode = ref('')
const regenerateLoading = ref(false)
const regenerateOtpRef = ref<InstanceType<typeof OtpInput> | null>(null)

onMounted(async () => {
  try {
    const status = await authApi.mfaStatus()
    mfaEnabled.value = status.enabled
  } catch (err) {
    ElMessage.error(err instanceof ApiError ? err.message : '两步验证状态加载失败。')
  } finally {
    mfaLoading.value = false
  }
  try {
    providers.value = await identityApi.providers()
    identities.value = await identityApi.myIdentities()
    passkeys.value = await passkeysApi.list()
  } catch {
    // 身份绑定信息加载失败不影响其他安全功能
  }
})

async function load() {
  mfaLoading.value = true
  try {
    const status = await authApi.mfaStatus()
    mfaEnabled.value = status.enabled
  } catch (err) {
    ElMessage.error(err instanceof ApiError ? err.message : '两步验证状态加载失败。')
  } finally {
    mfaLoading.value = false
  }
}

async function addPasskey() {
  passkeyLoading.value = true
  try {
    await passkeysApi.register(passkeyLabel.value.trim() || '我的 Passkey')
    passkeyLabel.value = ''
    passkeys.value = await passkeysApi.list()
    ElMessage.success('Passkey 已添加。')
  } catch (err) {
    ElMessage.error(err instanceof Error ? err.message : 'Passkey 添加失败。')
  } finally {
    passkeyLoading.value = false
  }
}

async function removePasskey(credentialId: string) {
  try {
    await ElMessageBox.confirm('移除这个 Passkey？', '移除 Passkey', { type: 'warning' })
    await passkeysApi.remove(credentialId)
    passkeys.value = await passkeysApi.list()
    ElMessage.success('Passkey 已移除。')
  } catch {
    // cancelled or failed
  }
}

async function startSetup() {
  try {
    const setup = await authApi.mfaSetup()
    setupSecret.value = setup.secret
    qrDataUrl.value = await QRCode.toDataURL(setup.otpauthUri, { width: 180, margin: 1 })
    enableCode.value = ''
    setupStep.value = 'scan'
    void nextTick(() => enableOtpRef.value?.focusFirst())
  } catch (err) {
    ElMessage.error(err instanceof ApiError ? err.message : '生成密钥失败，请稍后再试。')
  }
}

async function confirmEnable() {
  if (enableLoading.value) {
    return
  }
  if (!/^\d{6}$/.test(enableCode.value)) {
    ElMessage.warning('请输入验证器上的 6 位数字。')
    return
  }
  enableLoading.value = true
  try {
    const result = await authApi.mfaEnable(enableCode.value.trim())
    recoveryCodes.value = result.recoveryCodes
    setupStep.value = 'recovery'
    mfaEnabled.value = true
  } catch (err) {
    ElMessage.error(err instanceof ApiError ? err.message : '验证码不正确。')
    enableCode.value = ''
    void nextTick(() => enableOtpRef.value?.focusFirst())
  } finally {
    enableLoading.value = false
  }
}

async function copySecret() {
  try {
    await navigator.clipboard.writeText(setupSecret.value)
    ElMessage.success('密钥已复制。')
  } catch {
    ElMessage.error('复制失败，请手动抄写。')
  }
}

async function finishSetup() {
  setupStep.value = 'idle'
  enableCode.value = ''
  setupSecret.value = ''
  qrDataUrl.value = ''
  recoveryCodes.value = []
}

async function disableMfa() {
  if (disableLoading.value) {
    return
  }
  const code = disableForm.code.trim()
  if (!disableForm.password || !code) {
    ElMessage.warning('需要密码和当前验证码。')
    return
  }
  if (!disableUseRecovery.value && !/^\d{6}$/.test(code)) {
    ElMessage.warning('请输入 6 位验证码。')
    return
  }
  disableLoading.value = true
  try {
    await authApi.mfaDisable(disableForm.password, code)
    ElMessage.success('两步验证已关闭。')
    disableForm.password = ''
    disableForm.code = ''
    disableUseRecovery.value = false
    mfaEnabled.value = false
  } catch (err) {
    ElMessage.error(err instanceof ApiError ? err.message : '关闭失败，请检查输入。')
    if (!disableUseRecovery.value) {
      disableForm.code = ''
      void nextTick(() => disableOtpRef.value?.focusFirst())
    }
  } finally {
    disableLoading.value = false
  }
}

async function regenerate() {
  if (regenerateLoading.value) {
    return
  }
  if (!/^\d{6}$/.test(regenerateCode.value)) {
    ElMessage.warning('请输入当前 6 位验证码。')
    return
  }
  regenerateLoading.value = true
  try {
    const result = await authApi.mfaRegenerateRecoveryCodes(regenerateCode.value.trim())
    recoveryCodes.value = result.recoveryCodes
    recoveryVisible.value = true
    regenerateCode.value = ''
  } catch (err) {
    ElMessage.error(err instanceof ApiError ? err.message : '验证码不正确。')
    regenerateCode.value = ''
    void nextTick(() => regenerateOtpRef.value?.focusFirst())
  } finally {
    regenerateLoading.value = false
  }
}

function showRecoveryAgain() {
  if (recoveryCodes.value.length) {
    recoveryVisible.value = true
    return
  }
  ElMessage.info('先在上方输入当前验证码，生成新的恢复码。')
}

function toggleDisableRecovery() {
  disableUseRecovery.value = !disableUseRecovery.value
  disableForm.code = ''
  if (!disableUseRecovery.value) {
    void nextTick(() => disableOtpRef.value?.focusFirst())
  }
}

function handleDisableOtpComplete() {
  if (disableLoading.value) {
    return
  }
  if (!disableForm.password) {
    ElMessage.warning('请先输入当前密码，再输入验证码。')
    return
  }
  void disableMfa()
}

function downloadRecoveryCodes() {
  const blob = new Blob([recoveryCodes.value.join('\n')], { type: 'text/plain' })
  const url = URL.createObjectURL(blob)
  const link = document.createElement('a')
  link.href = url
  link.download = 'shyid-recovery-codes.txt'
  link.click()
  URL.revokeObjectURL(url)
}
</script>

<template>
  <PageHeader title="安全" description="管理邮箱、密码、两步验证和登录设备。" />

  <div class="page-card security-card">
    <section class="security-block">
      <div class="security-row">
        <div>
          <h2>邮箱</h2>
          <p class="muted small">用于接收安全通知和找回密码，修改后需完成邮件验证才会生效。</p>
        </div>
        <el-tag v-if="auth.user?.emailVerified" type="success" effect="plain">已验证</el-tag>
        <el-tag v-else-if="auth.user?.email" type="warning" effect="plain">待验证</el-tag>
        <el-tag v-else type="info" effect="plain">未绑定</el-tag>
      </div>
      <div class="mfa-body email-body">
        <p class="email-current">
          当前邮箱：
          <span v-if="auth.user?.email" class="mono">{{ auth.user.email }}</span>
          <span v-else class="muted">未绑定</span>
        </p>
        <el-form class="email-form" inline @submit.prevent="submitEmail">
          <el-form-item>
            <el-input
              v-model="emailInput"
              type="email"
              maxlength="255"
              autocomplete="email"
              :placeholder="auth.user?.email ? '输入新的邮箱地址' : '输入要绑定的邮箱地址'"
              style="width: 260px"
              @keyup.enter="submitEmail"
            />
          </el-form-item>
          <el-form-item>
            <el-button
              type="primary"
              plain
              :loading="emailSending"
              :disabled="!emailInput.trim()"
              @click="submitEmail"
            >
              {{ auth.user?.email ? '更换邮箱' : '绑定邮箱' }}
            </el-button>
          </el-form-item>
        </el-form>
        <p class="field-hint">点击后会向该邮箱发送验证链接，30 分钟内有效；完成验证前不会生效。</p>
        <el-alert
          v-if="pendingEmail"
          class="email-pending"
          type="success"
          :closable="false"
          show-icon
          :title="`验证邮件已发送至 ${pendingEmail}，请查收并在 30 分钟内点击邮件内链接完成验证。`"
        />
      </div>
    </section>

    <section class="security-row">
      <div>
        <h2>密码</h2>
        <p class="muted small">修改密码后，其他设备上的登录会被撤销。</p>
      </div>
      <RouterLink class="security-link" to="/change-password">
        <el-button>修改密码</el-button>
      </RouterLink>
    </section>

    <section class="security-block">
      <div class="security-row">
        <div>
          <h2>两步验证（TOTP）</h2>
          <p class="muted small">
            {{ mfaEnabled ? '已启用：登录时需要输入验证器上的 6 位数字。' : '用验证器 App（如 Google Authenticator）扫码开启。' }}
          </p>
        </div>
        <el-tag v-if="mfaEnabled" type="success" effect="plain">已启用</el-tag>
        <el-tag v-else type="info" effect="plain">未启用</el-tag>
      </div>

      <div v-loading="mfaLoading" class="mfa-body">
        <!-- enable flow -->
        <template v-if="!mfaEnabled && setupStep === 'idle'">
          <el-button type="primary" plain @click="startSetup">开启两步验证</el-button>
        </template>

        <template v-if="setupStep === 'scan'">
          <div class="mfa-scan">
            <img v-if="qrDataUrl" class="mfa-qr" :src="qrDataUrl" alt="TOTP 二维码" />
            <div class="mfa-secret-box">
              <p class="small muted">无法扫码？把密钥手动输入验证器：</p>
              <p class="mono secret-value">{{ setupSecret }}</p>
              <el-button size="small" link type="primary" @click="copySecret">复制密钥</el-button>
            </div>
          </div>
          <el-form inline @submit.prevent="confirmEnable">
            <el-form-item label="验证码">
              <OtpInput
                ref="enableOtpRef"
                v-model="enableCode"
                :disabled="enableLoading"
                autofocus
                @complete="confirmEnable"
              />
            </el-form-item>
            <el-form-item>
              <el-button
                type="primary"
                :loading="enableLoading"
                :disabled="enableCode.length !== 6"
                @click="confirmEnable"
              >
                确认启用
              </el-button>
            </el-form-item>
          </el-form>
        </template>

        <template v-if="setupStep === 'recovery'">
          <el-alert type="success" :closable="false" show-icon
            title="两步验证已启用。恢复码只显示这一次，请立即保存。" />
          <div class="recovery-grid">
            <code v-for="code in recoveryCodes" :key="code" class="mono">{{ code }}</code>
          </div>
          <el-button size="small" @click="downloadRecoveryCodes">下载 .txt</el-button>
          <el-button size="small" type="primary" @click="finishSetup">我已保存</el-button>
        </template>

        <!-- manage flow -->
        <template v-if="mfaEnabled && setupStep === 'idle'">
          <div class="mfa-manage">
            <div>
              <h3 class="manage-title">关闭两步验证</h3>
              <el-form inline @submit.prevent="disableMfa">
                <el-form-item>
                  <el-input
                    v-model="disableForm.password"
                    type="password"
                    show-password
                    placeholder="当前密码"
                    style="width: 180px"
                  />
                </el-form-item>
                <el-form-item v-if="disableUseRecovery">
                  <el-input
                    v-model="disableForm.code"
                    maxlength="32"
                    placeholder="当前恢复码"
                    style="width: 220px"
                  />
                </el-form-item>
                <el-form-item v-else>
                  <OtpInput
                    ref="disableOtpRef"
                    v-model="disableForm.code"
                    :disabled="disableLoading"
                    @complete="handleDisableOtpComplete"
                  />
                </el-form-item>
                <el-form-item>
                  <el-button
                    type="danger"
                    plain
                    :loading="disableLoading"
                    :disabled="!disableUseRecovery && disableForm.code.length !== 6"
                    @click="disableMfa"
                  >
                    关闭
                  </el-button>
                  <el-button link type="primary" @click="toggleDisableRecovery">
                    {{ disableUseRecovery ? '使用验证器验证码' : '使用恢复码' }}
                  </el-button>
                </el-form-item>
              </el-form>
            </div>
            <div>
              <h3 class="manage-title">恢复码</h3>
              <p class="muted small">旧码会被作废，生成一组新的恢复码。</p>
              <el-form inline @submit.prevent="regenerate">
                <el-form-item>
                  <OtpInput
                    ref="regenerateOtpRef"
                    v-model="regenerateCode"
                    :disabled="regenerateLoading"
                    @complete="regenerate"
                  />
                </el-form-item>
                <el-form-item>
                  <el-button
                    :loading="regenerateLoading"
                    :disabled="regenerateCode.length !== 6"
                    @click="regenerate"
                  >
                    重新生成
                  </el-button>
                </el-form-item>
                <el-form-item>
                  <el-button link type="primary" @click="showRecoveryAgain">查看本次</el-button>
                </el-form-item>
              </el-form>
            </div>
          </div>
        </template>

        <el-dialog v-model="recoveryVisible" title="恢复码（只显示一次）" width="360px">
          <div class="recovery-grid">
            <code v-for="code in recoveryCodes" :key="code" class="mono">{{ code }}</code>
          </div>
          <template #footer>
            <el-button size="small" @click="downloadRecoveryCodes">下载 .txt</el-button>
            <el-button type="primary" @click="recoveryVisible = false">我已保存</el-button>
          </template>
        </el-dialog>
      </div>
    </section>

    <section class="security-block">
      <div class="security-row">
        <div>
          <h2>Passkey</h2>
          <p class="muted small">使用设备指纹、安全密钥或密码管理器免密登录，并具备防钓鱼能力。</p>
        </div>
      </div>
      <div class="mfa-body">
        <el-form inline @submit.prevent="addPasskey">
          <el-form-item>
            <el-input v-model="passkeyLabel" maxlength="64" placeholder="Passkey 名称" />
          </el-form-item>
          <el-form-item>
            <el-button type="primary" plain :loading="passkeyLoading" @click="addPasskey">
              添加 Passkey
            </el-button>
          </el-form-item>
        </el-form>
        <ul v-if="passkeys.length" class="identity-list">
          <li v-for="passkey in passkeys" :key="passkey.credentialId" class="identity-item">
            <span>{{ passkey.label }} · {{ passkey.transports.join(', ') || '设备' }}</span>
            <el-button size="small" type="danger" plain @click="removePasskey(passkey.credentialId)">
              移除
            </el-button>
          </li>
        </ul>
        <p v-else class="muted small">还没有添加 Passkey。</p>
      </div>
    </section>

    <section class="security-block">
      <div class="security-row">
        <div>
          <h2>第三方身份</h2>
          <p class="muted small">绑定后可直接用第三方登录；解绑前需设置密码或保留其他方式。</p>
        </div>
      </div>
      <div class="mfa-body">
        <div class="idp-row">
          <el-button
            v-for="provider in providers"
            :key="provider.id"
            size="small"
            @click="bindProvider(provider.id)"
          >
            绑定 {{ provider.displayName }}
          </el-button>
        </div>
        <ul v-if="identities.length" class="identity-list">
          <li v-for="identity in identities" :key="identity.id" class="identity-item">
            <span>{{ identity.provider }} · {{ identity.displayName ?? '已绑定' }}</span>
            <el-button size="small" type="danger" plain @click="unlink(identity.id)">
              解绑
            </el-button>
          </li>
        </ul>
        <p v-else class="muted small">还没有绑定第三方身份。</p>
      </div>
    </section>

    <section class="security-row">
      <div>
        <h2>登录设备</h2>
        <p class="muted small">看到不认识的设备，撤销它并修改密码。</p>
      </div>
      <RouterLink class="security-link" to="/sessions">
        <el-button>查看设备</el-button>
      </RouterLink>
    </section>
  </div>
</template>

<style scoped>
.security-card {
  padding-top: 6px;
  padding-bottom: 6px;
}

.security-card > .security-row:first-child {
  padding-top: var(--space-4);
}

.security-card > .security-row:last-child {
  border-bottom: none;
}

.security-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--space-4);
  padding: var(--space-5) 0;
  border-bottom: 1px solid var(--color-line);
}

.security-row h2 {
  font-size: 18px;
  font-weight: 600;
}

.security-block {
  padding-bottom: var(--space-4);
  border-bottom: 1px solid var(--color-line);
}

.security-block > .security-row {
  border-bottom: none;
}

.security-link {
  text-decoration: none;
}

.security-link:hover {
  text-decoration: none;
}

.mfa-body {
  min-height: 40px;
  padding-top: var(--space-2);
}

.mfa-scan {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: var(--space-4);
  margin-bottom: var(--space-4);
}

.mfa-qr {
  width: 160px;
  height: 160px;
  border: 1px solid var(--color-line);
  background: #fff;
}

.mfa-secret-box .secret-value {
  margin: 4px 0;
  word-break: break-all;
}

.recovery-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: var(--space-2) var(--space-4);
  margin: var(--space-3) 0;
  max-width: 320px;
}

.mfa-manage {
  display: grid;
  gap: var(--space-5);
}

.idp-row {
  display: flex;
  flex-wrap: wrap;
  gap: var(--space-2);
  margin-bottom: var(--space-3);
}

.identity-list {
  margin: 0;
  padding: 0;
  list-style: none;
}

.identity-item {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--space-3);
  padding: var(--space-2) 0;
  border-bottom: 1px dashed var(--color-line);
  font-size: 14px;
}

.manage-title {
  margin-bottom: var(--space-2);
  font-size: 15px;
  font-weight: 600;
}

.email-body {
  padding-top: 0;
}

.email-current {
  margin: 0 0 var(--space-3);
  color: var(--color-silt);
  font-size: 14px;
}

.email-form :deep(.el-form-item) {
  margin-bottom: var(--space-2);
}

.field-hint {
  margin: 0 0 var(--space-3);
  color: var(--color-silt);
  font-size: 12px;
}

.email-pending {
  margin-top: var(--space-2);
}
</style>
