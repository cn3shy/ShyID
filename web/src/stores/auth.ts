import { computed, ref } from 'vue'
import { defineStore } from 'pinia'
import { authApi } from '@/api/auth'
import { refreshCsrf } from '@/api/csrf'
import { ApiError } from '@/api/http'
import type { LoginResponse, Me } from '@/api/types'

export const useAuthStore = defineStore('auth', () => {
  const user = ref<Me | null>(null)
  const loaded = ref(false)
  const loading = ref(false)

  const isAdmin = computed(() => user.value?.role === 'OWNER' || user.value?.role === 'ADMIN')
  const isDeveloper = computed(
    () => isAdmin.value || user.value?.role === 'DEVELOPER',
  )

  async function loadMe(): Promise<Me | null> {
    if (loaded.value) {
      return user.value
    }
    try {
      user.value = await authApi.me()
    } catch (error) {
      if (!(error instanceof ApiError) || error.status !== 401) {
        throw error
      }
      user.value = null
    } finally {
      loaded.value = true
    }
    return user.value
  }

  async function login(
    username: string,
    password: string,
    mfa?: { mfaTicket: string; totp: string },
  ): Promise<LoginResponse> {
    loading.value = true
    try {
      const result = await authApi.login(username, password, mfa)
      if (result.user) {
        user.value = result.user
        loaded.value = true
        await refreshCsrf()
      }
      return result
    } finally {
      loading.value = false
    }
  }

  async function register(input: {
    inviteCode: string
    username: string
    password: string
    displayName?: string
  }) {
    return authApi.register(input)
  }

  async function logout(): Promise<void> {
    try {
      await authApi.logout()
    } finally {
      user.value = null
      loaded.value = true
      await refreshCsrf()
    }
  }

  async function updateProfile(input: {
    displayName?: string
    bio?: string | null
  }): Promise<Me> {
    const updated = await authApi.updateProfile(input)
    user.value = updated
    return updated
  }

  async function changePassword(currentPassword: string, newPassword: string): Promise<void> {
    await authApi.changePassword(currentPassword, newPassword)
    if (user.value) {
      user.value = { ...user.value, mustChangePassword: false }
    }
    await refreshCsrf()
  }

  async function reload(): Promise<void> {
    user.value = await authApi.me()
    loaded.value = true
  }

  function setUser(value: Me | null): void {
    user.value = value
    loaded.value = value !== null
  }

  return {
    user,
    loaded,
    loading,
    isAdmin,
    isDeveloper,
    loadMe,
    login,
    register,
    logout,
    updateProfile,
    reload,
    setUser,
    changePassword,
  }
})
