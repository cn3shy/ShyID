<script setup lang="ts">
import { ref } from 'vue'
import { ElMessage } from 'element-plus'
import AuthLayout from '@/layouts/AuthLayout.vue'
import { authApi } from '@/api/auth'
import { ApiError } from '@/api/http'

const email = ref('')
const submitting = ref(false)
const sent = ref(false)

async function submit() {
  if (!email.value.trim()) return
  submitting.value = true
  try {
    await authApi.forgotPassword(email.value.trim())
    sent.value = true
  } catch (err) {
    ElMessage.error(err instanceof ApiError ? err.message : '提交失败，请稍后再试。')
  } finally {
    submitting.value = false
  }
}
</script>

<template>
  <AuthLayout>
    <p class="form-kicker">账号恢复</p>
    <h1 class="form-title">找回密码</h1>
    <p class="form-sub">输入已验证的邮箱，我们会发送一次性重置链接。</p>
    <el-alert v-if="sent" type="success" :closable="false" show-icon
      title="如果该邮箱已验证，重置邮件会很快送达。" />
    <el-form v-else label-position="top" @submit.prevent="submit">
      <el-form-item label="邮箱">
        <el-input v-model="email" type="email" maxlength="255" autocomplete="email" />
      </el-form-item>
      <el-button class="auth-submit" type="primary" native-type="submit" :loading="submitting">
        发送重置链接
      </el-button>
    </el-form>
    <p class="exchange"><RouterLink to="/login">返回登录</RouterLink></p>
  </AuthLayout>
</template>

<style scoped>
.auth-submit { width: 100%; margin-top: var(--space-2); }
.exchange { text-align: center; margin-top: var(--space-4); }
</style>
