import { computed, ref } from 'vue'
import { defineStore } from 'pinia'
import { authApi } from '@/api/auth'
import { getToken, setToken } from '@/utils/request'
import type { ChangePasswordRequest, CurrentUserResponse, LoginRequest } from '@/types/api'

export const useAuthStore = defineStore('auth', () => {
  const token = ref<string | null>(getToken())
  const user = ref<CurrentUserResponse | null>(null)
  const initialized = ref(false)

  const permList = computed<string[]>(() => user.value?.permList ?? [])
  const isAuthenticated = computed(() => Boolean(token.value))
  const username = computed(() => user.value?.username ?? '')
  const nickname = computed(() => user.value?.nickname || user.value?.username || '')

  async function login(payload: LoginRequest): Promise<void> {
    const response = await authApi.login(payload)
    setToken(response.token)
    token.value = response.token
    initialized.value = false
    await fetchMe()
  }

  async function fetchMe(): Promise<void> {
    if (!token.value) {
      user.value = null
      initialized.value = true
      return
    }
    try {
      user.value = await authApi.me()
    } catch (error) {
      clear()
      throw error
    } finally {
      initialized.value = true
    }
  }

  async function logout(): Promise<void> {
    try {
      if (token.value) await authApi.logout()
    } finally {
      clear()
    }
  }

  async function changePassword(payload: ChangePasswordRequest): Promise<void> {
    await authApi.changePassword(payload)
  }

  function clear(): void {
    setToken(null)
    token.value = null
    user.value = null
    initialized.value = true
  }

  return {
    token,
    user,
    initialized,
    permList,
    isAuthenticated,
    username,
    nickname,
    login,
    fetchMe,
    logout,
    changePassword,
    clear,
  }
})
