<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import AuthLayout from '@/layouts/AuthLayout.vue'
import { authApi } from '@/api/auth'
import { ApiError } from '@/api/http'

const router = useRouter()
const form = reactive({ newPassword: '', confirmPassword: '' })
const token = ref('')
const submitting = ref(false)
const ready = ref(false)

onMounted(() => {
  const fragment = new URLSearchParams(window.location.hash.slice(1))
  token.value = fragment.get('token') ?? ''
  ready.value = !!token.value
  if (!ready.value) ElMessage.error('重置链接无效，请重新获取。')
})

async function submit() {
  if (form.newPassword !== form.confirmPassword) {
    ElMessage.error('两次输入不一致。')
    return
  }
  submitting.value = true
  try {
    await authApi.resetPassword(token.value, form.newPassword)
    ElMessage.success('密码已重置，请重新登录。')
    void router.push('/login')
  } catch (err) {
    ElMessage.error(err instanceof ApiError ? err.message : '重置失败，请稍后再试。')
  } finally {
    submitting.value = false
  }
}
</script>

<template>
  <AuthLayout>
    <p class="form-kicker">账号恢复</p>
    <h1 class="form-title">设置新密码</h1>
    <p class="form-sub">新密码需要 10–128 个字符。</p>
    <el-form v-if="ready" label-position="top" @submit.prevent="submit">
      <el-form-item label="新密码">
        <el-input v-model="form.newPassword" type="password" show-password minlength="10" maxlength="128" />
      </el-form-item>
      <el-form-item label="再输一次">
        <el-input v-model="form.confirmPassword" type="password" show-password maxlength="128" />
      </el-form-item>
      <el-button class="auth-submit" type="primary" native-type="submit" :loading="submitting">
        保存新密码
      </el-button>
    </el-form>
  </AuthLayout>
</template>

<style scoped>
.auth-submit { width: 100%; margin-top: var(--space-2); }
</style>
