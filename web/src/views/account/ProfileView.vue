<script setup lang="ts">
import { computed, reactive, ref, watch } from 'vue'
import { ElMessage, type FormInstance, type FormRules } from 'element-plus'
import { authApi } from '@/api/auth'
import { ApiError } from '@/api/http'
import { useAuthStore } from '@/stores/auth'

const auth = useAuthStore()
const user = computed(() => auth.user)
const formRef = ref<FormInstance>()
const form = reactive({ displayName: '', bio: '', email: '' })
const rules: FormRules = {
  displayName: [
    { required: true, message: '请输入显示名', trigger: 'blur' },
    { max: 32, message: '最多 32 个字符', trigger: 'blur' },
  ],
  bio: [{ max: 280, message: '最多 280 个字符', trigger: 'blur' }],
  email: [{ type: 'email', message: '请输入有效邮箱', trigger: 'blur' }],
}
const saving = ref(false)
const uploading = ref(false)
const fileInput = ref<HTMLInputElement | null>(null)

watch(
  user,
  (value) => {
    form.displayName = value?.displayName ?? ''
    form.bio = value?.bio ?? ''
    form.email = value?.email ?? ''
  },
  { immediate: true },
)

const roleLabel = computed(() => {
  switch (user.value?.role) {
    case 'OWNER':
      return '站长'
    case 'ADMIN':
      return '管理员'
    case 'DEVELOPER':
      return '开发者'
    default:
      return 'Shy友'
  }
})

function chooseAvatar(): void {
  fileInput.value?.click()
}

async function onAvatarChange(event: Event): Promise<void> {
  const input = event.target as HTMLInputElement
  const file = input.files?.[0]
  input.value = ''
  if (!file) return
  if (!['image/jpeg', 'image/png', 'image/webp'].includes(file.type)) {
    ElMessage.error('头像只支持 JPG、PNG 或 WebP。')
    return
  }
  if (file.size > 2 * 1024 * 1024) {
    ElMessage.error('头像不能超过 2MB。')
    return
  }
  uploading.value = true
  try {
    await authApi.uploadAvatar(file)
    await auth.reload()
    ElMessage.success('头像已更新。')
  } catch (err) {
    ElMessage.error(err instanceof ApiError ? err.message : '头像上传失败。')
  } finally {
    uploading.value = false
  }
}

async function save() {
  const valid = await formRef.value?.validate().catch(() => false)
  if (!valid) return
  saving.value = true
  try {
    await auth.updateProfile({
      displayName: form.displayName,
      bio: form.bio.trim() || null,
    })
    if (form.email.trim() && form.email.trim() !== user.value?.email) {
      await authApi.requestEmailVerification(form.email.trim())
      await auth.reload()
      ElMessage.success('名片已保存，验证邮件已发送。')
      return
    }
    ElMessage.success('名片已保存。')
  } catch (err) {
    ElMessage.error(err instanceof ApiError ? err.message : '名片没有保存成功，请稍后再试。')
  } finally {
    saving.value = false
  }
}
</script>

<template>
  <section v-if="user" class="page-card profile-band">
    <div class="identity-row">
      <img v-if="user.avatarUrl" class="avatar" :src="user.avatarUrl" alt="" />
      <div v-else class="avatar avatar-placeholder" aria-hidden="true">
        {{ user.displayName.slice(0, 1) }}
      </div>
      <div>
        <h1 class="workspace-page-title">我的 ShyID · {{ user.displayName }}</h1>
        <div class="identity-meta">
          <span>@{{ user.username }}</span>
          <el-tag size="small" effect="plain">{{ roleLabel }}</el-tag>
          <span class="mono">{{ user.id.slice(0, 8) }}</span>
        </div>
      </div>
    </div>
    <p class="account-email">
      邮箱：{{ user.email || '未绑定' }}
      <el-tag v-if="user.emailVerified" size="small" type="success" effect="plain">已验证</el-tag>
      <el-tag v-else-if="user.email" size="small" type="warning" effect="plain">待验证</el-tag>
    </p>
    <p v-if="user.bio" class="bio">{{ user.bio }}</p>
  </section>

  <section class="page-card profile-card">
    <h2 class="section-title">编辑我的 ShyID 名片</h2>
    <p class="muted small">头像在 ShyID 集中保存，应用按授权范围读取。</p>

    <div class="avatar-editor">
      <img v-if="user?.avatarUrl" class="editor-avatar" :src="user.avatarUrl" alt="当前头像" />
      <div v-else class="editor-avatar editor-avatar--empty" aria-hidden="true">
        {{ user?.displayName.slice(0, 1) ?? 'S' }}
      </div>
      <div class="avatar-actions">
        <button class="upload-btn" type="button" :disabled="uploading" @click="chooseAvatar">
          {{ uploading ? '上传中…' : '上传头像' }}
        </button>
        <p class="upload-hint">JPG / PNG / WebP，最大 2MB。</p>
      </div>
      <input
        ref="fileInput"
        class="hidden-file"
        type="file"
        accept="image/jpeg,image/png,image/webp"
        @change="onAvatarChange"
      />
    </div>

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

      <el-form-item label="邮箱" for="email" prop="email">
        <el-input id="email" v-model="form.email" type="email" maxlength="255" placeholder="留空表示不绑定" />
        <p class="field-hint">修改邮箱后会发送验证邮件；验证完成前不会生效。</p>
      </el-form-item>

      <el-button type="primary" native-type="submit" :loading="saving">保存名片</el-button>
    </el-form>
  </section>
</template>

<style scoped>
.profile-band {
  background:
    radial-gradient(28rem 18rem at 88% -20%, rgba(227, 93, 118, 0.11), transparent 68%),
    var(--color-surface);
}

.identity-row {
  display: flex;
  align-items: center;
  gap: var(--space-4);
}

.identity-meta {
  display: flex;
  flex-wrap: wrap;
  gap: var(--space-3);
  align-items: center;
  margin-top: var(--space-2);
  color: var(--color-silt);
  font-size: 14px;
}

.avatar,
.editor-avatar {
  width: 64px;
  height: 64px;
  border-radius: var(--radius-pill);
  object-fit: cover;
  border: 1px solid var(--color-line);
}

.avatar-placeholder,
.editor-avatar--empty {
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

.account-email {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-top: var(--space-3);
  color: var(--color-silt);
  font-size: 14px;
}

.field-hint {
  margin: 4px 0 0;
  color: var(--color-silt);
  font-size: 12px;
}

.profile-card {
  margin-top: var(--space-4);
}

.profile-form {
  max-width: 620px;
}

.avatar-editor {
  display: flex;
  align-items: center;
  gap: 18px;
  margin-bottom: 24px;
  padding: 18px;
  border: 1px solid var(--color-line);
  border-radius: 16px;
  background: rgba(255, 255, 255, 0.62);
}

.editor-avatar {
  width: 72px;
  height: 72px;
  border-radius: 50%;
}

.avatar-actions { display: grid; gap: 6px; }
.upload-btn {
  border: 1px solid var(--color-line);
  background: #fff;
  color: var(--color-ink);
  border-radius: 999px;
  padding: 8px 16px;
  cursor: pointer;
  width: fit-content;
}
.upload-btn:disabled { opacity: .6; cursor: not-allowed; }
.upload-hint { margin: 0; color: var(--color-silt); font-size: 12px; }
.hidden-file { display: none; }

@media (max-width: 560px) {
  .identity-row {
    align-items: flex-start;
  }
}
</style>
