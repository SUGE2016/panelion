import type { useUserStore } from '@/store'

type UserStore = ReturnType<typeof useUserStore>

function stripBearer(raw: string) {
  return raw.replace(/^Bearer\s+/i, '').trim()
}

/** 同域 iframe 沿用 Viewer 已登录态，避免再进 Manager 自己的登录页。 */
export function adoptViewerSession(userStore: UserStore) {
  const raw = sessionStorage.getItem('token') || sessionStorage.getItem('accessToken') || ''
  const access = stripBearer(raw)
  if (access && !userStore.token) {
    userStore.setToken({
      access_token: access,
      refresh_token: '',
      expires_at: '',
      token_type: 'Bearer',
    })
    sessionStorage.setItem('accessToken', access)
  }
  const hasAuth = !!(userStore.authorities && Object.keys(userStore.authorities).length)
  if (!hasAuth) {
    try {
      const parsed = JSON.parse(sessionStorage.getItem('authorities') || 'null')
      if (parsed && typeof parsed === 'object' && Object.keys(parsed).length) {
        userStore.authorities = parsed
      }
    } catch {
      /* Viewer authorities 损坏时保持未登录，交给路由去登录页 */
    }
  }
  if (!userStore.userDetails) {
    const username = sessionStorage.getItem('username') || ''
    if (username) {
      userStore.userDetails = {
        username,
        realName: '',
        roles: '',
        userType: '',
        office: '',
        email: '',
        eMail: '',
      }
    }
  }
}
