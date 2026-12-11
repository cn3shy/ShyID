<script setup lang="ts">
import { computed, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage, type FormInstance, type FormRules } from 'element-plus'
import AuthLayout from '@/layouts/AuthLayout.vue'
import { apiUrl } from '@/config'
import { ApiError } from '@/api/http'
import { useAuthStore } from '@/stores/auth'

const auth = useAuthStore()
const router = useRouter()
const formRef = ref<FormInstance>()
const form = reactive({ currentPassword: '', newPassword: '', confirmPassword: '' })
const rules: FormRules = {
  currentPassword: [{ required: true, message: '请输入当前密码', trigger: 'blur' }],
  newPassword: [
    { required: true, message: '请输入新密码', trigger: 'blur' },
    { min: 10, max: 128, message: '10–128 个字符', trigger: 'blur' },
  ],
  confirmPassword: [
    { required: true, message: '请再输一次新密码', trigger: 'blur' },
    {
      validator: (_rule, value: string, callback) => {
        if (value !== form.newPassword) {
          callback(new Error('两次输入不一致，请重新输入。'))
        } else {
          callback()
        }
      },
      trigger: 'blur',
    },
  ],
}
const submitting = ref(false)
const forced = computed(() => auth.user?.mustChangePassword === true)

async function submit() {
  const valid = await formRef.value?.validate().catch(() => false)
  if (!valid) {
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
      window.location.assign(apiUrl(returnTo))
    } else {
      await router.push(safe ? returnTo : '/me')
    }
  } catch (err) {
    ElMessage.error(err instanceof ApiError ? err.message : '改密没有成功，请稍后再试。')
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

    <el-form
      ref="formRef"
      class="auth-form"
      :model="form"
      :rules="rules"
      label-position="top"
      @submit.prevent="submit"
    >
      <el-form-item label="当前密码" for="currentPassword" prop="currentPassword">
        <el-input
          id="currentPassword"
          v-model="form.currentPassword"
          type="password"
          show-password
          autocomplete="current-password"
        />
      </el-form-item>

      <el-form-item label="新密码" for="newPassword" prop="newPassword">
        <el-input
          id="newPassword"
          v-model="form.newPassword"
          type="password"
          show-password
          autocomplete="new-password"
          maxlength="128"
        />
      </el-form-item>
      <p class="field-hint">10–128 个字符。</p>

      <el-form-item label="再输一次新密码" for="confirmPassword" prop="confirmPassword">
        <el-input
          id="confirmPassword"
          v-model="form.confirmPassword"
          type="password"
          show-password
          autocomplete="new-password"
        />
      </el-form-item>

      <el-button
        class="auth-submit"
        type="primary"
        native-type="submit"
        :loading="submitting"
      >
        保存并继续
      </el-button>
    </el-form>
  </AuthLayout>
</template>

<style scoped>
.auth-submit {
  width: 100%;
  margin-top: var(--space-2);
}
</style>
