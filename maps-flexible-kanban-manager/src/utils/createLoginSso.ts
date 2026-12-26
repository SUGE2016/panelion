import { isRecord } from '@/utils/value'
import { buildSsoReturnUrl } from '@/utils/authNavigation'

const RING_R = 54

export const RING_LEN = 2 * Math.PI * RING_R

export function ringOffset(remainRatio: number) {
  return RING_LEN * (1 - remainRatio)
}

export type SsoMode = {
  providerName?: string
  enabled?: boolean
  disableLocalLogin?: boolean
  loginStyle?: string
  authorizePath?: string
}

export type SsoState = {
  providerName: string
  enabled: boolean
  disableLocalLogin: boolean
  autoJumping: boolean
  countdown: number
  remainRatio: number
  authorizePath: string
}

export function applySsoMode(mode: SsoMode | null | undefined, fallbackOidc?: boolean) {
  const src = mode || {}
  return {
    enabled: Boolean(src.enabled) || src.loginStyle === 'redirect' || Boolean(fallbackOidc),
    disableLocalLogin: Boolean(src.disableLocalLogin),
    authorizePath: src.authorizePath || '',
  }
}

export function createLoginSso(options: {
  authorizePath?: string
  fallbackOidc?: boolean
  countdownSec?: number
  probe?: () => Promise<unknown>
  onChange?: (state: SsoState) => void
}) {
  const countdownSec = options.countdownSec || 30
  const onChange = options.onChange || (() => {})
  let timer: ReturnType<typeof setInterval> | null = null
  let startedAt = 0
  const state: SsoState = {
    providerName: '',
    enabled: false,
    disableLocalLogin: false,
    autoJumping: false,
    countdown: countdownSec,
    remainRatio: 1,
    authorizePath: options.authorizePath || '',
  }

  function emit() {
    onChange(state)
  }

  function stopAutoJump() {
    if (timer != null) {
      clearInterval(timer)
      timer = null
    }
    state.autoJumping = false
    emit()
  }

  function loginReturnUrl() {
    return buildSsoReturnUrl(window.location.href)
  }

  function goAuthorize() {
    stopAutoJump()
    const base = state.authorizePath || options.authorizePath
    if (!base) return
    const sep = base.includes('?') ? '&' : '?'
    window.location.href = `${base}${sep}return=${encodeURIComponent(loginReturnUrl())}`
  }

  function startAutoJump() {
    stopAutoJump()
    state.autoJumping = true
    state.countdown = countdownSec
    state.remainRatio = 1
    startedAt = Date.now()
    emit()
    timer = setInterval(() => {
      const left = countdownSec - (Date.now() - startedAt) / 1000
      state.countdown = Math.max(0, Math.ceil(left))
      state.remainRatio = Math.max(0, left / countdownSec)
      emit()
      if (left <= 0) {
        stopAutoJump()
        goAuthorize()
      }
    }, 80)
  }

  async function start() {
    let mode: SsoMode = {}
    try {
      if (options.probe) {
        const res = await options.probe()
        const candidate = isRecord(res) && 'result' in res ? res.result : res
        if (isRecord(candidate)) {
          mode = {
            providerName: typeof candidate.providerName === 'string' ? candidate.providerName.trim() : '',
            enabled: candidate.enabled === true,
            disableLocalLogin: candidate.disableLocalLogin === true,
            loginStyle: typeof candidate.loginStyle === 'string' ? candidate.loginStyle : undefined,
            authorizePath: typeof candidate.authorizePath === 'string' ? candidate.authorizePath : undefined,
          }
        }
      }
    } catch {
      mode = {}
    }
    const applied = applySsoMode(mode, options.fallbackOidc)
    state.providerName = mode.providerName || ''
    state.enabled = applied.enabled
    state.disableLocalLogin = applied.disableLocalLogin
    if (applied.authorizePath) {
      state.authorizePath = applied.authorizePath
    }
    emit()
    const serverOn = Boolean(mode.enabled) || mode.loginStyle === 'redirect'
    if (state.enabled && serverOn) {
      startAutoJump()
    }
    return state
  }

  function showLocalForm() {
    if (state.disableLocalLogin) return false
    if (!state.enabled) return true
    return !state.autoJumping
  }

  return {
    state,
    start,
    startAutoJump,
    stopAutoJump,
    chooseLocal: stopAutoJump,
    goAuthorize,
    showLocalForm,
  }
}
