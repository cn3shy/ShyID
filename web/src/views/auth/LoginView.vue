<script setup lang="ts">
import { reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage, type FormInstance, type FormRules } from 'element-plus'
import AuthLayout from '@/layouts/AuthLayout.vue'
import { apiUrl } from '@/config'
import { ApiError } from '@/api/http'
import { useAuthStore } from '@/stores/auth'

const auth = useAuthStore()
const route = useRoute()
const router = useRouter()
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

      <el-button
        class="auth-submit"
        type="primary"
        native-type="submit"
        :loading="submitting"
      >
        {{ mfaStep ? '验证并登录' : '登录 ShyID' }}
      </el-button>

      <p v-if="!mfaStep" class="field-hint">连续 5 次失败会锁定 15 分钟。</p>
    </el-form>

    <p v-if="!mfaStep" class="exchange">
      <span>还没有 ShyID？</span>
      <RouterLink to="/register">用邀请码注册</RouterLink>
    </p>
  </AuthLayout>
</template>

<style scoped>
.auth-submit {
  width: 100%;
  margin-top: var(--space-2);
}

.mfa-note {
  margin-bottom: var(--space-3);
  color: var(--color-silt);
  font-size: 13px;
}
</style>
