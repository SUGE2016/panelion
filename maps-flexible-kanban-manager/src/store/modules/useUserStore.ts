import { defineStore } from 'pinia';
import type { Principal, Token, ResponsePrincipal, Authorities } from '@/types';
import { ref, computed } from 'vue';

export const useUserStore = defineStore('user', () => {
  const userDetails = ref<Principal | null>(null)
  const token = ref<string | null>(null)
  const isExpired = ref<boolean>(true)
  const authorities = ref<Authorities | null>(null)
  const setBaseState = (state: ResponsePrincipal) => {
    const { authorities: auth, details, ...rest } = state
    userDetails.value = { ...details, ...rest }
    authorities.value = auth
  }
  const setToken = (state: Token) => {
    token.value = state.access_token
  }
  const clearState = () => {
    userDetails.value = null
    token.value = null
    authorities.value = null
    isExpired.value = true
  }
  const username = computed(() => userDetails.value?.username || '')
  const realName = computed(() => userDetails.value?.realName || '')

  return {
    userDetails,
    token,
    isExpired,
    setBaseState,
    authorities,
    setToken,
    clearState,
    username,
    realName
  }
}, {
  persist: {
    storage: sessionStorage,
    paths: ['token', 'userDetails', 'authorities'],
  },
});

export function setToken(state: Token) {
  useUserStore().setToken(state)
}

export function getUserInfo() {
  return useUserStore().userDetails
}
