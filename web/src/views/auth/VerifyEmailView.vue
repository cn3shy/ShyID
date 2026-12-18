<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import AuthLayout from '@/layouts/AuthLayout.vue'
import { authApi } from '@/api/auth'
import { ApiError } from '@/api/http'
import { useAuthStore } from '@/stores/auth'

const router = useRouter()
const auth = useAuthStore()
const state = ref<'loading' | 'done' | 'error'>('loading')

onMounted(async () => {
  const fragment = new URLSearchParams(window.location.hash.slice(1))
  const token = fragment.get('token')
  if (!token) {
    state.value = 'error'
    return
  }
  try {
    await authApi.confirmEmail(token)
    state.value = 'done'
    ElMessage.success('邮箱已验证。')
    await auth.reload()
  } catch (err) {
    state.value = 'error'
    ElMessage.error(err instanceof ApiError ? err.message : '验证失败，请稍后再试。')
  }
})

function finish() {
  void router.push(auth.user ? '/me' : '/login')
}
</script>

<template>
  <AuthLayout>
    <p class="form-kicker">邮箱验证</p>
    <h1 class="form-title">
      {{ state === 'loading' ? '正在验证…' : state === 'done' ? '验证成功' : '验证失败' }}
    </h1>
    <p class="form-sub">
      {{ state === 'loading' ? '请稍候。' : state === 'done' ? '这个邮箱已经绑定到你的 ShyID。' : '链接可能已过期或已经使用。' }}
    </p>
    <el-button v-if="state !== 'loading'" class="auth-submit" type="primary" @click="finish">
      继续
    </el-button>
  </AuthLayout>
</template>

<style scoped>
.auth-submit { width: 100%; margin-top: var(--space-2); }
</style>
