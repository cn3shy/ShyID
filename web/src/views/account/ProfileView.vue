<script setup lang="ts">
import { computed, reactive, ref, watch } from 'vue'
import AccountLayout from '@/layouts/AccountLayout.vue'
import { ApiError } from '@/api/http'
import { useAuthStore } from '@/stores/auth'

const auth = useAuthStore()
const user = computed(() => auth.user)
const form = reactive({ displayName: '', avatarUrl: '', bio: '' })
const error = ref('')
const saved = ref(false)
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
  error.value = ''
  saved.value = false
  saving.value = true
  try {
    await auth.updateProfile({
      displayName: form.displayName,
      avatarUrl: form.avatarUrl.trim() || null,
      bio: form.bio.trim() || null,
    })
    saved.value = true
  } catch (err) {
    error.value = err instanceof ApiError ? err.message : '名片没有保存成功，请稍后再试。'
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
            <span class="pill">{{ roleLabel }}</span>
            <span class="mono">{{ user.id.slice(0, 8) }}</span>
          </div>
        </div>
      </div>
      <p v-if="user.bio" class="bio">{{ user.bio }}</p>
    </section>

    <section>
      <h2 class="section-title">编辑我的 ShyID 名片</h2>
      <p class="muted small">显示名、头像和简介会展示给已停靠的 Shy港。</p>

      <form class="form-stack profile-form" @submit.prevent="save">
        <p v-if="error" class="form-error" role="alert">{{ error }}</p>
        <p v-if="saved" class="note-ok" role="status">名片已保存。</p>

        <div class="field">
          <label for="displayName">显示名</label>
          <input id="displayName" v-model="form.displayName" maxlength="32" required />
        </div>

        <div class="field">
          <label for="avatarUrl">头像地址</label>
          <input id="avatarUrl" v-model="form.avatarUrl" maxlength="512" placeholder="https://…" />
          <span class="field-hint">只接受 HTTPS 链接。</span>
        </div>

        <div class="field">
          <label for="bio">简介</label>
          <textarea id="bio" v-model="form.bio" maxlength="280" rows="3"></textarea>
          <span class="field-hint">{{ form.bio.length }} / 280</span>
        </div>

        <button class="btn btn-primary" type="submit" :disabled="saving">
          {{ saving ? '正在保存…' : '保存名片' }}
        </button>
      </form>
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

.profile-form {
  max-width: 520px;
}

.note-ok {
  color: var(--color-jade);
  font-size: 13px;
}
</style>
