<template>
  <main class="panelion-login">
    <img
      v-if="showLoginBackground"
      class="login-bg-img"
      :src="loginBgUrl"
      alt=""
      @error="handleBgError"
    >
    <div class="auth-card">
      <div class="auth-brand">
        <img
          v-if="showLoginLogo"
          :src="loginLogoSrc"
          alt=""
          @error="handleLogoError"
        >
        <img
          v-else
          src="/menuFavicon.png"
          alt=""
        >
        Panelion
      </div>
      <p
        v-if="!ready"
        class="auth-note"
        role="status"
      >
        正在连接登录服务…
      </p>
      <template v-else-if="!showLocalForm">
        <h1>统一登录</h1>
        <p class="auth-note">
          使用组织账号访问元件管理
        </p>
        <button
          type="button"
          class="auth-primary"
          @click="ssoCtl.goAuthorize()"
        >
          通过{{ sso.providerName || '组织账号' }}登录
        </button>
        <div class="auth-row">
          <span v-if="sso.autoJumping">{{ sso.countdown }} 秒后自动跳转</span>
          <button
            v-if="!sso.disableLocalLogin"
            type="button"
            class="auth-link"
            @click="ssoCtl.chooseLocal()"
          >
            使用本地账号
          </button>
        </div>
      </template>
      <form
        v-else
        @submit.prevent="login"
      >
        <h1>元件管理登录</h1>
        <label class="auth-field">用户名
          <input
            v-model.trim="userInfo.username"
            placeholder="请输入用户名"
            autocomplete="username"
            required
          >
        </label>
        <label class="auth-field">密码
          <input
            v-model="userInfo.password"
            type="password"
            placeholder="请输入密码"
            autocomplete="current-password"
            required
          >
        </label>
        <button
          type="submit"
          class="auth-primary"
          :disabled="loading"
        >
          登录
        </button>
        <button
          v-if="sso.enabled"
          type="button"
          class="auth-provider"
          @click="ssoCtl.goAuthorize()"
        >
          通过{{ sso.providerName || '组织账号' }}登录
        </button>
        <div class="auth-row">
          <button
            type="button"
            class="auth-link"
            @click="back"
          >
            取消
          </button>
        </div>
      </form>
      <p class="auth-version">
        {{ viewConfig.version }}
      </p>
    </div>
  </main>
</template>

<script setup lang="ts">
import type { Principal, Token } from '@/types'
import { computed, onMounted, onUnmounted, reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { storeToRefs } from 'pinia'
import { ElMessage } from 'element-plus'
import { createLoginSso } from '@/utils/createLoginSso'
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
const ready = ref(false)

const userInfo = reactive({
    username: '',
    password: '',
})

const sso = reactive({
    enabled: false,
    providerName: '',
    disableLocalLogin: false,
    autoJumping: false,
    countdown: 30,
    remainRatio: 1,
})

const ssoCtl = createLoginSso({
    authorizePath: window.__APP_CONFIG__?.ssoAuthorize || '/flexible-kanban/auth/sso/authorize',
    countdownSec: 5,
    fallbackOidc: window.__APP_CONFIG__?.auth === 'oidc',
    probe: () => getSsoModeApi(),
    onChange(state: typeof sso) {
        Object.assign(sso, {
            enabled: state.enabled,
            providerName: state.providerName,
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
    if (loading.value) return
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
    ready.value = true
})

onUnmounted(() => {
    ssoCtl.stopAutoJump()
})
</script>

<style src="../../assets/panelion-login.css"></style>
<style scoped>
.login-bg-img { position:absolute; inset:0; width:100%; height:100%; object-fit:cover; }
</style>
