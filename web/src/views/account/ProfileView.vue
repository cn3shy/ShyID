<script setup lang="ts">
import { computed, reactive, ref, watch } from 'vue'
import { ElMessage, type FormInstance, type FormRules } from 'element-plus'
import AccountLayout from '@/layouts/AccountLayout.vue'
import { ApiError } from '@/api/http'
import { useAuthStore } from '@/stores/auth'

const auth = useAuthStore()
const user = computed(() => auth.user)
const formRef = ref<FormInstance>()
const form = reactive({ displayName: '', avatarUrl: '', bio: '' })
const rules: FormRules = {
  displayName: [
    { required: true, message: '请输入显示名', trigger: 'blur' },
    { max: 32, message: '最多 32 个字符', trigger: 'blur' },
  ],
  avatarUrl: [{ max: 512, message: '最多 512 个字符', trigger: 'blur' }],
  bio: [{ max: 280, message: '最多 280 个字符', trigger: 'blur' }],
}
const saving = ref(false)

watch(
  user,
  (value) => {
    form.displayName = value?.displayName ?? ''
    form.avatarUrl = value?.avatarUrl ?? ''
    form.bio = value?.bio ?? ''
  },
  { immediate: true },
)

const roleLabel = computed(() => {
  switch (user.value?.role) {
    case 'OWNER':
      return '站长'
    case 'ADMIN':
      return '管理员'
    default:
      return 'Shy友'
  }
})

async function save() {
  const valid = await formRef.value?.validate().catch(() => false)
  if (!valid) {
    return
  }
  saving.value = true
  try {
    await auth.updateProfile({
      displayName: form.displayName,
      avatarUrl: form.avatarUrl.trim() || null,
      bio: form.bio.trim() || null,
    })
    ElMessage.success('名片已保存。')
  } catch (err) {
    ElMessage.error(err instanceof ApiError ? err.message : '名片没有保存成功，请稍后再试。')
  } finally {
    saving.value = false
  }
}
</script>

<template>
  <AccountLayout>
    <section v-if="user" class="identity-band">
      <div class="identity-row">
        <img v-if="user.avatarUrl" class="avatar" :src="user.avatarUrl" alt="" />
        <div v-else class="avatar avatar-placeholder" aria-hidden="true">
          {{ user.displayName.slice(0, 1) }}
        </div>
        <div>
          <h1>我的 ShyID · {{ user.displayName }}</h1>
          <div class="identity-meta">
            <span>@{{ user.username }}</span>
            <el-tag size="small" effect="plain">{{ roleLabel }}</el-tag>
            <span class="mono">{{ user.id.slice(0, 8) }}</span>
          </div>
        </div>
      </div>
      <p v-if="user.bio" class="bio">{{ user.bio }}</p>
    </section>

    <section class="page-card profile-card">
      <h2 class="section-title">编辑我的 ShyID 名片</h2>
      <p class="muted small">显示名、头像和简介会展示给已停靠的 Shy港。</p>

      <el-form
        ref="formRef"
        class="profile-form"
        :model="form"
        :rules="rules"
        label-position="top"
        @submit.prevent="save"
      >
        <el-form-item label="显示名" for="displayName" prop="displayName">
          <el-input id="displayName" v-model="form.displayName" maxlength="32" />
        </el-form-item>

        <el-form-item label="头像地址" for="avatarUrl" prop="avatarUrl">
          <el-input id="avatarUrl" v-model="form.avatarUrl" maxlength="512" placeholder="https://…" />
        </el-form-item>
        <p class="field-hint">只接受 HTTPS 链接。</p>

        <el-form-item label="简介" for="bio" prop="bio">
          <el-input
            id="bio"
            v-model="form.bio"
            type="textarea"
            :rows="3"
            maxlength="280"
            show-word-limit
          />
        </el-form-item>

        <el-button type="primary" native-type="submit" :loading="saving">保存名片</el-button>
      </el-form>
    </section>
  </AccountLayout>
</template>

<style scoped>
.identity-row {
  display: flex;
  align-items: center;
  gap: var(--space-4);
}

.avatar {
  width: 64px;
  height: 64px;
  border-radius: var(--radius-pill);
  object-fit: cover;
  border: 1px solid var(--color-line);
}

.avatar-placeholder {
  display: grid;
  place-items: center;
  background: rgba(217, 85, 126, 0.12);
  color: var(--color-rose);
  font-family: var(--font-display);
  font-size: 28px;
}

.bio {
  max-width: 60ch;
  margin-top: var(--space-3);
  color: var(--color-silt);
}

.profile-card {
  margin-top: var(--space-4);
}

.profile-form {
  max-width: 620px;
}
</style>
