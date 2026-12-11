<script setup lang="ts">
import { reactive, ref } from 'vue'
import { ElMessage, type FormInstance, type FormRules } from 'element-plus'
import AuthLayout from '@/layouts/AuthLayout.vue'
import { ApiError } from '@/api/http'
import { useAuthStore } from '@/stores/auth'

const auth = useAuthStore()
const formRef = ref<FormInstance>()
const form = reactive({
  inviteCode: '',
  username: '',
  password: '',
  confirmPassword: '',
  displayName: '',
})
const rules: FormRules = {
  inviteCode: [{ required: true, message: '请输入邀请码', trigger: 'blur' }],
  username: [
    { required: true, message: '请输入用户名', trigger: 'blur' },
    { min: 3, max: 24, message: '3–24 个字符', trigger: 'blur' },
    { pattern: /^[A-Za-z0-9_-]+$/, message: '只能用字母、数字、_ 或 -', trigger: 'blur' },
  ],
  displayName: [{ max: 32, message: '最多 32 个字符', trigger: 'blur' }],
  password: [
    { required: true, message: '请输入密码', trigger: 'blur' },
    { min: 10, max: 128, message: '10–128 个字符', trigger: 'blur' },
  ],
  confirmPassword: [
    { required: true, message: '请再输一次密码', trigger: 'blur' },
    {
      validator: (_rule, value: string, callback) => {
        if (value !== form.password) {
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
const created = ref(false)

async function submit() {
  const valid = await formRef.value?.validate().catch(() => false)
  if (!valid) {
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
    ElMessage.error(err instanceof ApiError ? err.message : '注册没有成功，请稍后再试。')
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

      <el-form
        ref="formRef"
        class="auth-form"
        :model="form"
        :rules="rules"
        label-position="top"
        @submit.prevent="submit"
      >
        <el-form-item label="邀请码" for="inviteCode" prop="inviteCode">
          <el-input id="inviteCode" v-model="form.inviteCode" autocomplete="off" />
        </el-form-item>

        <el-form-item label="用户名" for="username" prop="username">
          <el-input
            id="username"
            v-model="form.username"
            autocomplete="username"
            maxlength="24"
          />
        </el-form-item>
        <p class="field-hint">3–24 个字母、数字、_ 或 -，之后不可更改。</p>

        <el-form-item label="显示名（可选）" for="displayName" prop="displayName">
          <el-input id="displayName" v-model="form.displayName" maxlength="32" />
        </el-form-item>

        <el-form-item label="密码" for="password" prop="password">
          <el-input
            id="password"
            v-model="form.password"
            type="password"
            show-password
            autocomplete="new-password"
            maxlength="128"
          />
        </el-form-item>
        <p class="field-hint">至少 10 个字符。</p>

        <el-form-item label="再输一次密码" for="confirmPassword" prop="confirmPassword">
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
          创建我的 ShyID
        </el-button>
      </el-form>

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
        <RouterLink class="el-button el-button--primary" to="/login">去登录</RouterLink>
      </p>
    </template>
  </AuthLayout>
</template>

<style scoped>
.auth-submit {
  width: 100%;
  margin-top: var(--space-2);
}
</style>
