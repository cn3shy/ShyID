<script setup lang="ts">
import { reactive, ref } from 'vue'
import AuthLayout from '@/layouts/AuthLayout.vue'
import { ApiError } from '@/api/http'
import { useAuthStore } from '@/stores/auth'

const auth = useAuthStore()
const form = reactive({
  inviteCode: '',
  username: '',
  password: '',
  confirmPassword: '',
  displayName: '',
})
const error = ref('')
const submitting = ref(false)
const created = ref(false)

async function submit() {
  error.value = ''
  if (form.password !== form.confirmPassword) {
    error.value = '两次输入不一致，请重新输入。'
    return
  }
  submitting.value = true
  try {
    await auth.register({
      inviteCode: form.inviteCode.trim(),
      username: form.username.trim(),
      password: form.password,
      displayName: form.displayName.trim() || undefined,
    })
    created.value = true
  } catch (err) {
    error.value = err instanceof ApiError ? err.message : '注册没有成功，请稍后再试。'
  } finally {
    submitting.value = false
  }
}
</script>

<template>
  <AuthLayout>
    <template v-if="!created">
      <p class="form-kicker">从一张邀请码开始</p>
      <h1 class="form-title">注册一个 ShyID</h1>
      <p class="form-sub">注册后，你会得到一张自己的 ShyID 名片。</p>

      <form class="form-stack" @submit.prevent="submit">
        <p v-if="error" class="form-error" role="alert">{{ error }}</p>

        <div class="field">
          <label for="inviteCode">邀请码</label>
          <input id="inviteCode" v-model="form.inviteCode" autocomplete="off" required />
        </div>

        <div class="field">
          <label for="username">用户名</label>
          <input
            id="username"
            v-model="form.username"
            autocomplete="username"
            required
            minlength="3"
            maxlength="24"
            pattern="[A-Za-z0-9_-]+"
          />
          <span class="field-hint">3–24 个字母、数字、_ 或 -，之后不可更改。</span>
        </div>

        <div class="field">
          <label for="displayName">显示名（可选）</label>
          <input id="displayName" v-model="form.displayName" maxlength="32" />
        </div>

        <div class="field">
          <label for="password">密码</label>
          <input
            id="password"
            v-model="form.password"
            type="password"
            autocomplete="new-password"
            required
            minlength="10"
            maxlength="128"
          />
          <span class="field-hint">至少 10 个字符。</span>
        </div>

        <div class="field">
          <label for="confirmPassword">再输一次密码</label>
          <input
            id="confirmPassword"
            v-model="form.confirmPassword"
            type="password"
            autocomplete="new-password"
            required
          />
        </div>

        <button class="btn btn-primary" type="submit" :disabled="submitting">
          {{ submitting ? '正在创建…' : '创建我的 ShyID' }}
        </button>
      </form>

      <p class="exchange">
        <span>已经有 ShyID？</span>
        <RouterLink to="/login">去登录</RouterLink>
      </p>
    </template>

    <template v-else>
      <p class="form-kicker">注册完成</p>
      <h1 class="form-title">ShyID 已创建</h1>
      <p class="form-sub">现在用刚才的用户名和密码登录。</p>
      <p class="exchange">
        <RouterLink class="btn btn-primary" to="/login">去登录</RouterLink>
      </p>
    </template>
  </AuthLayout>
</template>
