<template>
  <div id="login">
    <img
      v-if="showLoginBackground"
      class="login-bg-img"
      :src="loginBgUrl"
      alt="login-bg"
      @error="handleBgError"
    >
    <div class="login-body">
      <div class="body">
        <div class="body-buttom">
          <div class="title">
            <h1>登录</h1>
            <div class="title-right">
              <div
                v-if="showLoginLogo"
                class="logo"
              >
                <img
                  class="logo-img"
                  :src="loginLogoSrc"
                  alt="logo"
                  @error="handleLogoError"
                >
              </div>
              <button
                v-if="sso.enabled && showLocalForm"
                type="button"
                class="auth-corner"
                @click="ssoCtl.goAuthorize()"
              >
                <img
                  class="auth-mark"
                  src="@/assets/imgs/logo.png"
                  alt=""
                >
                <span>统一登录</span>
              </button>
            </div>
          </div>
          <div
            v-if="sso.enabled && sso.autoJumping"
            class="sso-wait"
          >
            <button
              type="button"
              class="sso-orb"
              @click="ssoCtl.goAuthorize()"
            >
              <svg
                class="sso-ring"
                viewBox="0 0 120 120"
                aria-hidden="true"
              >
                <circle
                  class="sso-ring-track"
                  cx="60"
                  cy="60"
                  r="54"
                />
                <circle
                  class="sso-ring-progress"
                  cx="60"
                  cy="60"
                  r="54"
                  :stroke-dasharray="ringLen"
                  :stroke-dashoffset="ringDash"
                />
              </svg>
              <img
                class="sso-logo"
                src="@/assets/imgs/logo.png"
                alt="统一登录"
              >
            </button>
            <p class="sso-hint">
              {{ sso.countdown }} 秒后前往统一登录，点击圆环立即跳转
            </p>
            <button
              v-if="!sso.disableLocalLogin"
              type="button"
              class="other-way"
              @click="ssoCtl.chooseLocal()"
            >
              取消自动跳转
            </button>
          </div>
          <template v-if="showLocalForm">
            <div class="user-name">
              <span class="form-label">用户名</span>
              <el-input
                v-model.trim="userInfo.username"
                class="userInput"
                placeholder="请输入用户名"
                clearable
              />
              <br>
              <br>
              <span class="form-label">密码</span>
              <el-input
                v-model.trim="userInfo.password"
                class="userInput"
                type="password"
                placeholder="请输入密码"
                show-password
                @keyup.enter="login"
              />
            </div>
            <br>
            <div>
              <el-button
                :loading="loading"
                class="login_btn"
                type="primary"
                size="large"
                @click="login"
              >
                <span v-if="loading">登录&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;</span><span
                  v-else
                >&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;登录&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;</span>
              </el-button>
            </div>
            <br>
            <div>
              <el-button
                class="cancel_btn"
                type="primary"
                size="large"
                @click="back"
              >
                &nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;取消&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;
              </el-button>
            </div>
          </template>
          <p class="version-style">
            {{ viewConfig.version || "KANBAN 2026" }}
          </p>
        </div>
      </div>
    </div>
  </div>
</template>

<script setup lang="ts">
import type { Principal, Token } from '@/types'
import { computed, onMounted, onUnmounted, reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { storeToRefs } from 'pinia'
import { ElMessage } from 'element-plus'
import { createLoginSso, RING_LEN, ringOffset } from '@/utils/createLoginSso'
import { useConfigStore, useUserStore } from '@/store'
import { asyncRoutes } from '@/router'
import { getFirstAccessiblePath } from '@/utils/permission'
import { formatImageUrl } from '@/utils'
import { cleanLoginQuery, getPostLoginLocation } from '@/utils/authNavigation'
import { getSsoModeApi, getUserApi, loginApi } from '@/service/api/auth'

const router = useRouter()
const route = useRoute()
const configStore = useConfigStore()
const userStore = useUserStore()
const { viewConfig } = storeToRefs(configStore)

const loading = ref(false)
const bgErrorState = ref(false)
const logoErrorState = ref(false)
const ringLen = RING_LEN

const userInfo = reactive({
    username: '',
    password: '',
})

const sso = reactive({
    enabled: false,
    disableLocalLogin: false,
    autoJumping: false,
    countdown: 30,
    remainRatio: 1,
})

const ssoCtl = createLoginSso({
    authorizePath: window.__APP_CONFIG__?.ssoAuthorize || '/flexible-kanban/auth/sso/authorize',
    fallbackOidc: window.__APP_CONFIG__?.auth === 'oidc',
    probe: () => getSsoModeApi(),
    onChange(state: typeof sso) {
        Object.assign(sso, {
            enabled: state.enabled,
            disableLocalLogin: state.disableLocalLogin,
            autoJumping: state.autoJumping,
            countdown: state.countdown,
            remainRatio: state.remainRatio,
        })
    },
})

const showLocalForm = computed(() => {
    if (sso.disableLocalLogin) return false
    if (!sso.enabled) return true
    return !sso.autoJumping
})

const ringDash = computed(() => ringOffset(sso.remainRatio))

const loginBgUrl = computed(() => {
    if (bgErrorState.value || !viewConfig.value?.loginBackground) {
        return ''
    }
    return formatImageUrl(viewConfig.value.loginBackground)
})

const showLoginBackground = computed(() => !!loginBgUrl.value)

const loginLogoSrc = computed(() => {
    if (logoErrorState.value || !viewConfig.value?.loginLogo) {
        return ''
    }
    return formatImageUrl(viewConfig.value.loginLogo, '')
})

const showLoginLogo = computed(() => !!loginLogoSrc.value)

const handleBgError = () => {
    bgErrorState.value = true
}

const handleLogoError = () => {
    logoErrorState.value = true
}

const setTokenState = (result: Pick<Token, "access_token"> & Partial<Token> & { user_id?: string; username?: string }) => {
    if (!result) return
    const accessToken = result.access_token || ''
    sessionStorage.setItem('loginState', '1')
    sessionStorage.setItem('accessToken', accessToken)
    if (result.user_id) {
        sessionStorage.setItem('userId', result.user_id)
    }
    userStore.setToken({
        access_token: accessToken,
        refresh_token: result.refresh_token || '',
        expires_at: result.expires_at || '',
        token_type: result.token_type || 'Bearer',
    })
}

const applyUserState = (result: Principal) => {
    if (!result) return
    userStore.userDetails = result
    if (result.authorities) {
        userStore.authorities = result.authorities
    }
    sessionStorage.setItem('username', result.username || '')
    sessionStorage.setItem('department', result.department || '')
    if (result.user_id) {
        sessionStorage.setItem('userId', result.user_id)
    }
}

const afterLogin = async (loginQuery: Record<string, unknown> = route.query) => {
    ssoCtl.stopAutoJump()
    const auths = await getUserApi()
    if (auths?.code === 0 && auths?.result) {
        applyUserState(auths.result)
    }
    const targetPath = getFirstAccessiblePath(asyncRoutes, userStore.authorities) || '/widgets'
    await router.replace(getPostLoginLocation(loginQuery, targetPath))
}

const consumeSsoCallback = async () => {
    const token = route.query.sso_token
    if (typeof token !== 'string' || !token) return false
    const loginQuery = cleanLoginQuery(route.query as Record<string, unknown>)
    setTokenState({
        access_token: String(token),
        user_id: typeof route.query.user_id === 'string' ? route.query.user_id : undefined,
        username: typeof route.query.username === 'string' ? route.query.username : undefined,
    })
    await router.replace({ path: '/login', query: loginQuery })
    await afterLogin(loginQuery)
    return true
}

const login = async () => {
    if (!userInfo.username || !userInfo.password) {
        ElMessage.warning('信息不完整')
        return
    }
    loading.value = true
    try {
        const res = await loginApi({
            username: userInfo.username,
            password: userInfo.password,
        })
        if (res && res.code === 0 && res.result) {
            setTokenState(res.result)
            await afterLogin()
        } else {
            ElMessage.warning(res?.message || '登录失败')
        }
    } finally {
        loading.value = false
    }
}

const back = () => {
    router.back()
}

onMounted(async () => {
    if (await consumeSsoCallback()) return
    await ssoCtl.start()
})

onUnmounted(() => {
    ssoCtl.stopAutoJump()
})
</script>

<style scoped lang="scss">
#login {
    height: 100vh;
    width: 100vw;
    position: relative;
    overflow: hidden;
    background-color: #f3f5f9;
}

.login-bg-img {
    width: 100%;
    height: 100%;
    position: absolute;
    top: 0;
    left: 0;
    object-fit: cover;
    object-position: center;
    z-index: 0;
}

.login-body {
    width: 100%;
    height: 100vh;
    position: absolute;
    top: 0;
    left: 0;
    display: flex;
    justify-content: center;
    align-items: center;
    z-index: 1;
}

.body {
    width: 580px;
}

.body-buttom {
    width: 100%;
    padding: 58px 80px 0;
    background-color: rgba(255, 255, 255, 1);
    text-align: center;
    box-shadow: 0px 0px 50px 15px rgba(30, 30, 30, 0.8);
}

.title {
    height: 56px;
    display: flex;
    justify-content: space-between;
    align-items: center;

    h1 {
        margin: 0;
        font-size: 42px;
        height: 56px;
        line-height: 56px;
        font-weight: bold;
    }
}

.title-right {
    display: flex;
    align-items: center;
    gap: 16px;
}

.auth-corner {
    display: inline-flex;
    flex-direction: column;
    align-items: center;
    gap: 6px;
    padding: 0;
    border: 0;
    background: none;
    color: #5b6d86;
    cursor: pointer;
    line-height: 1.3;
    flex: none;
}

.auth-mark {
    width: 36px;
    height: 36px;
    object-fit: contain;
}

.auth-corner span {
    font-size: 12px;
    letter-spacing: 0.02em;
}

.auth-corner:hover {
    color: #364a68;
}

.logo {
    height: 50px;
    width: 178px;
    display: flex;
    align-items: center;
    justify-content: flex-end;
}

.logo-img {
    max-height: 50px;
    max-width: 178px;
    object-fit: contain;
    object-position: right center;
}

.user-name {
    margin-top: 28px;
    font-size: 18px;

    .form-label {
        display: block;
        text-align: left;
        font-size: 18px;
        height: 24px;
        line-height: 24px;
    }

    .userInput {
        width: 100%;
        margin-top: 10px;
    }

    .userInput :deep(.el-input__inner) {
        height: 55px;
        font-size: 18px;
    }
}

.login_btn {
    width: 420px;
    height: 55px;
    margin-top: 25px;
    font-size: 18px;
    border-radius: 3px;
    border: none;
    background-color: #364a68;
    color: #fff;
}

.cancel_btn:hover,
.login_btn:hover {
    border: none !important;
}

.cancel_btn {
    width: 420px;
    height: 55px;
    font-size: 18px;
    border-radius: 3px;
    border: none;
    background-color: #e3e9f2;
    color: #364a68;
}

.version-style {
    padding: 46px 0 33px 0;
    font-size: 16px;
    color: #cad5e5;
}

.sso-wait {
    margin: 28px 0 8px;
}

.sso-orb {
    position: relative;
    width: 132px;
    height: 132px;
    border: 0;
    padding: 0;
    background: transparent;
    cursor: pointer;
}

.sso-ring {
    position: absolute;
    inset: 0;
    transform: rotate(-90deg);
}

.sso-ring-track,
.sso-ring-progress {
    fill: none;
    stroke-width: 5;
}

.sso-ring-track {
    stroke: #d5deea;
}

.sso-ring-progress {
    stroke: #364a68;
    stroke-linecap: round;
}

.sso-logo {
    position: absolute;
    top: 50%;
    left: 50%;
    width: 84px;
    height: 84px;
    border-radius: 50%;
    transform: translate(-50%, -50%);
}

.sso-hint {
    margin: 16px 0 0;
    font-size: 13px;
    color: #5b6d86;
    line-height: 1.5;
}

.other-way {
    margin-top: 18px;
    border: 0;
    background: none;
    color: #2f4a6d;
    font-size: 15px;
    cursor: pointer;
    text-decoration: underline;
}
</style>
