<script setup lang="ts">
import { nextTick, onMounted, reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage, type FormInstance, type FormRules } from 'element-plus'
import AuthLayout from '@/layouts/AuthLayout.vue'
import OtpInput from '@/components/OtpInput.vue'
import { apiUrl } from '@/config'
import { identityApi } from '@/api/identity'
import { authApi } from '@/api/auth'
import { ApiError } from '@/api/http'
import { useAuthStore } from '@/stores/auth'
import { passkeysApi } from '@/api/passkeys'
import { refreshCsrf } from '@/api/csrf'
import QRCode from 'qrcode'

const auth = useAuthStore()
const route = useRoute()
const router = useRouter()
const providers = ref<Array<{ id: string; displayName: string }>>([])
const formRef = ref<FormInstance>()
const enrollmentTicket = ref('')
const recoveryCodes = ref<string[]>([])
const passkeyLoginEnabled = ref(true)
const useRecoveryCode = ref(false)
const otpRef = ref<InstanceType<typeof OtpInput> | null>(null)
const form = reactive({
  username: '',
  password: '',
  mfaTicket: '',
  totp: '',
})
const mfaStep = ref(false)
const rules: FormRules = {
  username: [{ required: true, message: '请输入用户名', trigger: 'blur' }],
  password: [{ required: true, message: '请输入密码', trigger: 'blur' }],
}
const submitting = ref(false)

function thirdPartyLogin(providerId: string) {
  const redirect = typeof route.query.redirect === 'string'
    ? `&redirect=${encodeURIComponent(route.query.redirect)}` : ''
  window.location.assign(apiUrl(`/api/v1/auth/${providerId}/start?intent=login${redirect}`))
}

function readFragment(): URLSearchParams {
  const raw = window.location.hash.startsWith('#')
    ? window.location.hash.slice(1) : ''
  return new URLSearchParams(raw)
}

async function startEnrollment(ticket: string) {
  enrollmentTicket.value = ticket
  if (!qrDataUrl.value || !setupSecret.value) {
    const setup = await authApi.mfaEnrollmentSetup(ticket)
    qrDataUrl.value = await QRCode.toDataURL(setup.otpauthUri, { width: 180, margin: 1 })
    setupSecret.value = setup.secret
  }
  if (!mfaStep.value) {
    useRecoveryCode.value = false
    form.totp = ''
    mfaStep.value = true
    ElMessage.warning('管理员已要求两步验证，请先完成绑定。')
    focusOtp()
  }
}

async function completeEnrollment() {
  if (submitting.value) {
    return
  }
  const code = form.totp.trim()
  if (!/^\d{6}$/.test(code)) {
    ElMessage.warning('请输入验证器上的 6 位数字。')
    return
  }
  if (!enrollmentTicket.value) {
    ElMessage.error('绑定会话已失效，请返回重新登录。')
    return
  }
  submitting.value = true
  try {
    const result = await authApi.mfaEnrollmentComplete({
      mfaTicket: enrollmentTicket.value,
      code,
    })
    recoveryCodes.value = result.recoveryCodes
    if (result.login.user) {
      auth.setUser(result.login.user)
      await refreshCsrf()
    }
    handleComplete(result.login)
    ElMessage.success('两步验证已启用，请保存恢复码。')
  } catch (err) {
    ElMessage.error(err instanceof ApiError ? err.message : '绑定失败，请重试。')
    form.totp = ''
    focusOtp()
  } finally {
    submitting.value = false
  }
}

function resetMfaState() {
  mfaStep.value = false
  enrollmentTicket.value = ''
  form.mfaTicket = ''
  form.totp = ''
  useRecoveryCode.value = false
  qrDataUrl.value = ''
  setupSecret.value = ''
  recoveryCodes.value = []
}

function focusOtp() {
  void nextTick(() => otpRef.value?.focusFirst())
}

function toggleRecoveryMode() {
  useRecoveryCode.value = !useRecoveryCode.value
  form.totp = ''
  if (!useRecoveryCode.value) {
    focusOtp()
  }
}

function handleOtpComplete() {
  if (submitting.value) {
    return
  }
  if (enrollmentTicket.value) {
    void completeEnrollment()
    return
  }
  void submit()
}

async function passkeyLogin() {
  submitting.value = true
  try {
    const result = await passkeysApi.login()
    if (result.user) {
      auth.setUser(result.user)
      await refreshCsrf()
    }
    handleComplete(result)
  } catch (err) {
    ElMessage.error(err instanceof Error ? err.message : 'Passkey 登录失败。')
  } finally {
    submitting.value = false
  }
}

const qrDataUrl = ref('')
const setupSecret = ref('')

onMounted(async () => {
  try {
    const config = await authApi.config()
    passkeyLoginEnabled.value = config.passkeyLoginEnabled
  } catch {
    passkeyLoginEnabled.value = true
  }
  const fragment = readFragment()
  const enrollTicket = fragment.get('enrollTicket')
  if (enrollTicket) {
    try {
      await startEnrollment(enrollTicket)
    } catch (err) {
      ElMessage.error(err instanceof ApiError ? err.message : '无法开始强制绑定。')
    }
  } else if (fragment.get('error') === 'phishing_resistant_required') {
    ElMessage.error('这个应用要求使用 Passkey 登录。')
  }
  try {
    providers.value = await identityApi.providers()
  } catch {
    // 第三方登录不可用不影响密码登录
  }
  if (route.query.identity === 'not_linked') {
    ElMessage.info('该第三方身份还没有绑定 ShyID；请先注册登录后到「安全」页绑定。')
  }
})

function redirectTarget(): string {
  return localPath(typeof route.query.redirect === 'string' ? route.query.redirect : null) ?? '/me'
}

function localPath(value: string | null): string | null {
  if (!value || !value.startsWith('/') || value.startsWith('//')) {
    return null
  }
  if (
    value.startsWith('/api/') ||
    value.startsWith('/login') ||
    value.startsWith('/register') ||
    value.startsWith('/oauth2/consent')
  ) {
    return null
  }
  return value
}

function isServerRedirect(target: string): boolean {
  return target.startsWith('/oauth2/') || target.startsWith('/connect/')
}

function handleComplete(result: {
  user: { mustChangePassword: boolean } | null
  returnTo: string | null
}) {
  const target = localPath(result.returnTo) ?? redirectTarget()
  if (result.user?.mustChangePassword) {
    if (result.returnTo) {
      sessionStorage.setItem('shyid.returnTo', target)
    }
    void router.push('/change-password')
  } else if (isServerRedirect(target)) {
    window.location.assign(apiUrl(target))
  } else {
    void router.push(target)
  }
}

async function submit() {
  if (enrollmentTicket.value) {
    await completeEnrollment()
    return
  }
  const valid = await formRef.value?.validate().catch(() => false)
  if (!valid) {
    return
  }
  submitting.value = true
  try {
    const mfa = mfaStep.value
      ? { mfaTicket: form.mfaTicket, totp: form.totp.trim() }
      : undefined
    const result = await auth.login(form.username, form.password, mfa)
    if (result.mfaRequired && result.mfaTicket) {
      form.mfaTicket = result.mfaTicket
      form.totp = ''
      useRecoveryCode.value = false
      mfaStep.value = true
      focusOtp()
      return
    }
    if (result.mfaEnrollmentRequired && result.mfaTicket) {
      await startEnrollment(result.mfaTicket)
      return
    }
    handleComplete(result)
  } catch (err) {
    if (err instanceof ApiError && err.code === 'mfa_challenge_invalid') {
      resetMfaState()
      ElMessage.error(err.message)
    } else {
      if (mfaStep.value && !useRecoveryCode.value) {
        form.totp = ''
        focusOtp()
      }
      ElMessage.error(err instanceof ApiError ? err.message : '登录没有成功，请稍后再试。')
    }
  } finally {
    submitting.value = false
  }
}
</script>

<template>
  <AuthLayout>
    <p class="form-kicker">欢迎回来，Shy友</p>
    <h1 class="form-title">登录 ShyID</h1>
    <p class="form-sub">用一套身份登录你的应用。</p>

    <el-form
      ref="formRef"
      class="auth-form"
      :model="form"
      :rules="rules"
      label-position="top"
      @submit.prevent="submit"
    >
      <template v-if="!mfaStep">
        <el-form-item label="用户名" for="username" prop="username">
          <el-input
            id="username"
            v-model="form.username"
            name="username"
            autocomplete="username"
            maxlength="24"
          />
        </el-form-item>

        <el-form-item label="密码" for="password" prop="password">
          <el-input
            id="password"
            v-model="form.password"
            name="password"
            type="password"
            show-password
            autocomplete="current-password"
            maxlength="128"
          />
        </el-form-item>
      </template>

      <template v-else>
        <p class="mfa-note">
          {{ enrollmentTicket
            ? '扫描二维码后输入验证器上的 6 位数字，将自动确认绑定。'
            : useRecoveryCode
              ? '输入恢复码后点击“验证并登录”。'
              : '输入验证器上的 6 位数字，填满后自动验证。' }}
        </p>
        <img v-if="enrollmentTicket && qrDataUrl" class="mfa-qr" :src="qrDataUrl" alt="TOTP 二维码" />
        <p v-if="enrollmentTicket && setupSecret" class="mono secret-value">{{ setupSecret }}</p>
        <el-form-item v-if="enrollmentTicket || !useRecoveryCode" label="两步验证码">
          <OtpInput
            ref="otpRef"
            v-model="form.totp"
            :disabled="submitting"
            autofocus
            @complete="handleOtpComplete"
          />
        </el-form-item>
        <el-form-item v-else label="恢复码" for="recovery-code">
          <el-input
            id="recovery-code"
            v-model="form.totp"
            autocomplete="off"
            maxlength="32"
            placeholder="例如 abcd-efgh-ijkl-mnop"
          />
        </el-form-item>
        <div class="mfa-links">
          <el-button v-if="!enrollmentTicket" link type="primary" @click="toggleRecoveryMode">
            {{ useRecoveryCode ? '使用验证器验证码' : '使用恢复码' }}
          </el-button>
          <el-button link type="primary" @click="resetMfaState">
            返回重新登录
          </el-button>
        </div>
      </template>

      <div class="login-actions">
        <el-button
          v-if="!enrollmentTicket"
          class="auth-submit"
          type="primary"
          native-type="submit"
          :loading="submitting"
          :disabled="mfaStep && !useRecoveryCode && form.totp.length !== 6"
        >
          {{ mfaStep ? '验证并登录' : '登录 ShyID' }}
        </el-button>

        <el-button
          v-if="enrollmentTicket"
          :loading="submitting"
          :disabled="form.totp.length !== 6"
          @click="completeEnrollment"
        >
          确认绑定并登录
        </el-button>

        <p v-if="!mfaStep" class="field-hint login-hint">
          连续 5 次失败会锁定 15 分钟。
        </p>
      </div>
    </el-form>

    <template v-if="providers.length">
      <div class="idp-divider"><span>或使用第三方登录</span></div>
      <div class="idp-buttons">
        <el-button v-for="provider in providers" :key="provider.id" @click="thirdPartyLogin(provider.id)">
          使用 {{ provider.displayName }} 登录
        </el-button>
      </div>
    </template>

    <el-button v-if="passkeyLoginEnabled" class="passkey-button" :loading="submitting" @click="passkeyLogin">
      使用 Passkey 登录
    </el-button>

    <p v-if="!mfaStep" class="exchange">
      <RouterLink to="/forgot-password">忘记密码？</RouterLink>
    </p>

    <p v-if="!mfaStep" class="exchange">
      <span>还没有 ShyID？</span>
      <RouterLink to="/register">用邀请码注册</RouterLink>
    </p>
  </AuthLayout>
</template>

<style scoped>
.login-actions {
  display: grid;
  gap: 12px;
  margin-top: var(--space-2);
}

.auth-submit.el-button {
  width: 100%;
  height: 48px;
  margin: 0;
  border-radius: 12px;
  font-size: 15px;
  letter-spacing: 0.02em;
}

.login-hint {
  margin: 0;
  text-align: center;
}

.mfa-note {
  margin-bottom: var(--space-3);
  color: var(--color-silt);
  font-size: 13px;
}

.mfa-links {
  display: flex;
  flex-wrap: wrap;
  gap: var(--space-2);
}

.idp-divider {
  display: flex;
  align-items: center;
  gap: var(--space-3);
  margin: var(--space-5) 0 var(--space-3);
  color: var(--color-silt);
  font-size: 12px;
}

.idp-divider::before,
.idp-divider::after {
  content: "";
  flex: 1;
  height: 1px;
  background: var(--color-line);
}

.idp-buttons {
  display: flex;
  flex-wrap: wrap;
  gap: var(--space-2);
}

.passkey-button {
  width: 100%;
  margin-top: var(--space-3);
}

.mfa-qr {
  width: 160px;
  height: 160px;
  background: #fff;
  border: 1px solid var(--color-line);
}

.secret-value {
  word-break: break-all;
  font-size: 12px;
}
</style>
