import type { ApiResponse } from '@/types/api'
import type { Principal, Token } from '@/types'
import type { SsoMode } from '@/utils/createLoginSso'
import { Get, Post } from ".."
import { useUserStore } from '@/store'
import { buildLoginHash } from '@/utils/authNavigation'

let isHandlingExpired = false

function getKanbanUrl() {
  const url = window.__APP_CONFIG__?.kanbanApiUrl || '/flexible-kanban'
  return String(url).replace(/\/$/, '')
}

export function loginExpiredHandler() {
  if (isHandlingExpired) return
  isHandlingExpired = true

  try {
    const userStore = useUserStore()
    userStore.clearState()

    ;['user', 'userId', 'token', 'accessToken', 'authorities', 'regiondata', 'loginState'].forEach((key) => {
      sessionStorage.removeItem(key)
    })

    if (!window.location.hash.startsWith('#/login')) {
      window.location.hash = buildLoginHash(window.location.hash)
    }
  } finally {
    setTimeout(() => {
      isHandlingExpired = false
    }, 300)
  }
}

export function loginApi(data: { username: string; password: string }) {
  return Post<ApiResponse<Token & { user_id?: string }>>(
    {
      url: `${getKanbanUrl()}/auth/login`,
      data,
      headers: { skipAuth: true },
    },
    { loading: false }
  )
}

export function getSsoModeApi() {
  return Get<ApiResponse<SsoMode>>(
    {
      url: `${getKanbanUrl()}/auth/sso`,
      headers: { skipAuth: true },
    },
    { loading: false }
  )
}

export function logoutApi() {
  return Post(
    {
      url: `${getKanbanUrl()}/auth/logout`,
    },
    { loading: false }
  )
}

export function getUserApi() {
  return Get<ApiResponse<Principal>>(
    {
      url: `${getKanbanUrl()}/user/detail`,
      params: { userID: sessionStorage.getItem('userId') },
    },
    { loading: false }
  )
}

export function getUiConfigApi() {
  return Promise.resolve({ code: 0, result: null })
}
