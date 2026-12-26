const RING_R = 54

export const RING_LEN = 2 * Math.PI * RING_R

export function ringOffset(remainRatio) {
  return RING_LEN * (1 - remainRatio)
}

export function applySsoMode(mode) {
  const src = mode || {}
  return {
    enabled: Boolean(src.enabled) || src.loginStyle === 'redirect',
    disableLocalLogin: Boolean(src.disableLocalLogin),
    authorizePath: src.authorizePath || '',
  }
}

export function createLoginSso(options) {
  const countdownSec = options.countdownSec || 30
  const onChange = options.onChange || (() => {})
  let timer = null
  let startedAt = 0
  const state = {
    providerName: '',
    enabled: false,
    disableLocalLogin: false,
    autoJumping: false,
    countdown: countdownSec,
    remainRatio: 1,
    authorizePath: options.authorizePath || '',
    fault: '',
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

  async function goAuthorize() {
    stopAutoJump()
    state.autoJumping = true
    state.countdown = 0
    emit()
    let url = state.authorizePath || options.authorizePath
    if (!url) {
      state.autoJumping = false
      state.fault = '还没有统一登录地址。'
      emit()
      return
    }
    if (typeof options.remember === 'function' && options.remember()) {
      url += (url.indexOf('?') >= 0 ? '&' : '?') + 'remember=1'
    }
    try {
      const res = await fetch(url, { method: 'GET', redirect: 'manual', credentials: 'include' })
      if (res.type === 'opaqueredirect' || (res.status >= 200 && res.status < 400)) {
        state.fault = ''
        window.location.href = url
        return
      }
      state.fault = faultText(res.status || 0)
    } catch (e) {
      state.fault = '暂时连不上统一登录。请确认登录服务已启动后再试。'
    }
    state.autoJumping = false
    emit()
  }

  let cancelled = false

  function chooseLocal() {
    cancelled = true
    state.fault = ''
    stopAutoJump()
  }

  function faultText(status) {
    if (status === 404 || status === 410) {
      return '统一登录这个地址没有页面（' + status + '）。可以先用本机账号登录。'
    }
    if (status >= 500) {
      return '统一登录服务出现问题（' + status + '）。可以先用本机账号登录。'
    }
    return '统一登录没有打开（' + status + '）。可以先用本机账号登录。'
  }

  function startAutoJump() {
    if (cancelled) return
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
    let mode = {}
    if (options.loadConfig) {
      try {
        const res = await options.loadConfig()
        mode = (res && res.result) || res || {}
      } catch (e) {
        mode = {}
      }
    }
    const applied = applySsoMode(mode)
    state.providerName = typeof mode.providerName === 'string' ? mode.providerName.trim() : ''
    state.enabled = applied.enabled
    state.disableLocalLogin = applied.disableLocalLogin
    if (applied.authorizePath) {
      state.authorizePath = applied.authorizePath
    }
    emit()
    if (state.enabled) {
      startAutoJump()
    }
    return state
  }

  return {
    state,
    start,
    startAutoJump,
    stopAutoJump,
    chooseLocal,
    goAuthorize,
  }
}
