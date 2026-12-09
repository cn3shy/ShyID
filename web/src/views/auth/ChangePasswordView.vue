<script setup lang="ts">
import { computed, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import AuthLayout from '@/layouts/AuthLayout.vue'
import { ApiError } from '@/api/http'
import { useAuthStore } from '@/stores/auth'

const auth = useAuthStore()
const router = useRouter()
const form = reactive({ currentPassword: '', newPassword: '', confirmPassword: '' })
const error = ref('')
const submitting = ref(false)
const forced = computed(() => auth.user?.mustChangePassword === true)

async function submit() {
  error.value = ''
  if (form.newPassword !== form.confirmPassword) {
    error.value = '两次输入不一致，请重新输入。'
    return
  }
  submitting.value = true
  try {
    await auth.changePassword(form.currentPassword, form.newPassword)
    const returnTo = sessionStorage.getItem('shyid.returnTo')
    sessionStorage.removeItem('shyid.returnTo')
    const safe =
      returnTo &&
      returnTo.startsWith('/') &&
      !returnTo.startsWith('//') &&
      !returnTo.startsWith('/api/') &&
      !returnTo.startsWith('/oauth2/consent')
    if (safe && (returnTo.startsWith('/oauth2/') || returnTo.startsWith('/connect/'))) {
      window.location.assign(returnTo)
    } else {
      await router.push(safe ? returnTo : '/me')
    }
  } catch (err) {
    error.value = err instanceof ApiError ? err.message : '改密没有成功，请稍后再试。'
  } finally {
    submitting.value = false
  }
}
</script>

<template>
  <AuthLayout>
    <p class="form-kicker">{{ forced ? '首次登录' : '账户安全' }}</p>
    <h1 class="form-title">{{ forced ? '先换一个只有你知道的密码' : '修改密码' }}</h1>
    <p class="form-sub">
      {{ forced ? '这个临时密码只用于第一次登录。' : '修改后，其他设备上的登录会被撤销。' }}
    </p>

    <form class="form-stack" @submit.prevent="submit">
      <p v-if="error" class="form-error" role="alert">{{ error }}</p>

      <div class="field">
        <label for="currentPassword">当前密码</label>
        <input
          id="currentPassword"
          v-model="form.currentPassword"
          type="password"
          autocomplete="current-password"
          required
        />
      </div>

      <div class="field">
        <label for="newPassword">新密码</label>
        <input
          id="newPassword"
          v-model="form.newPassword"
          type="password"
          autocomplete="new-password"
          required
          minlength="10"
          maxlength="128"
        />
        <span class="field-hint">10–128 个字符。</span>
      </div>

      <div class="field">
        <label for="confirmPassword">再输一次新密码</label>
        <input
          id="confirmPassword"
          v-model="form.confirmPassword"
          type="password"
          autocomplete="new-password"
          required
        />
      </div>

      <button class="btn btn-primary" type="submit" :disabled="submitting">
        {{ submitting ? '正在保存…' : '保存并继续' }}
      </button>
    </form>
  </AuthLayout>
</template>
