<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage, type FormInstance, type FormRules } from 'element-plus'
import AuthLayout from '@/layouts/AuthLayout.vue'
import { apiUrl } from '@/config'
import { identityApi } from '@/api/identity'
import { ApiError } from '@/api/http'
import { useAuthStore } from '@/stores/auth'

const auth = useAuthStore()
const route = useRoute()
const router = useRouter()
const providers = ref<Array<{ id: string; displayName: string }>>([])
const formRef = ref<FormInstance>()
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

onMounted(async () => {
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
      mfaStep.value = true
      return
    }
    handleComplete(result)
  } catch (err) {
    if (err instanceof ApiError && err.code === 'mfa_challenge_invalid') {
      mfaStep.value = false
      form.mfaTicket = ''
      form.totp = ''
      ElMessage.error(err.message)
    } else {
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
    <p class="form-sub">一个 ShyID，停靠你所有的 Shy港。</p>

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
        <p class="mfa-note">输入两步验证器上的 6 位数字；恢复码也可以在这里使用。</p>
        <el-form-item label="两步验证码" for="totp">
          <el-input
            id="totp"
            v-model="form.totp"
            autocomplete="one-time-code"
            inputmode="numeric"
            maxlength="16"
            placeholder="6 位数字或恢复码"
          />
        </el-form-item>
        <el-button link type="primary" @click="mfaStep = false; form.mfaTicket = ''">
          返回重新登录
        </el-button>
      </template>

      <div class="login-actions">
        <el-button
          class="auth-submit"
          type="primary"
          native-type="submit"
          :loading="submitting"
        >
          {{ mfaStep ? '验证并登录' : '登录 ShyID' }}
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
</style>
