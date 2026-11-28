<template>
  <el-container
    class="app-shell"
    :class="{ 'is-embed': !showHeader }"
  >
    <el-aside
      v-if="showHeader"
      :width="sidebarWidth"
      class="app-aside"
    >
      <AppSidebar
        :menus="sideMenus"
        :collapsed="isCollapsed"
        @toggle="toggleCollapse"
      />
    </el-aside>
    <el-container class="app-main">
      <el-header
        v-if="showHeader"
        class="app-header"
      >
        <div class="header-left">
          <el-breadcrumb separator=">">
            <el-breadcrumb-item
              v-for="item in breadcrumbs"
              :key="item.path"
            >
              {{ item.label }}
            </el-breadcrumb-item>
          </el-breadcrumb>
        </div>
        <div class="header-right">
          <el-tag
            class="status-tag"
            type="success"
            effect="plain"
          >
            {{ t('header.connection.success') }}
          </el-tag>
          <FontSizeSwitcher />
          <el-dropdown @command="changeLanguage">
            <el-button
              class="lang-btn"
              size="small"
            >
              {{ localeLabel }}
              <el-icon class="ml-1">
                <ArrowDown />
              </el-icon>
            </el-button>
            <template #dropdown>
              <el-dropdown-menu>
                <el-dropdown-item command="zh">
                  中文
                </el-dropdown-item>
                <el-dropdown-item command="en">
                  English
                </el-dropdown-item>
              </el-dropdown-menu>
            </template>
          </el-dropdown>
          <el-dropdown
            trigger="click"
            @command="handleUserCommand"
          >
            <div
              class="user-info"
              style="cursor: pointer"
            >
              <div class="user-text">
                <div class="welcome">
                  Welcome, {{ username || 'Admin' }}
                </div>
                <div class="meta">
                  已登录
                </div>
              </div>
              <el-avatar size="small">
                {{ username ? username.charAt(0).toUpperCase() : 'A' }}
              </el-avatar>
            </div>
            <template #dropdown>
              <el-dropdown-menu>
                <el-dropdown-item command="logout">
                  退出登录
                </el-dropdown-item>
              </el-dropdown-menu>
            </template>
          </el-dropdown>
        </div>
      </el-header>
      <el-main class="app-content">
        <nav
          v-if="!showHeader && embedTabs.length > 1"
          class="embed-nav"
        >
          <button
            v-for="tab in embedTabs"
            :key="tab.path"
            type="button"
            :class="{ active: tab.path === activeEmbedTab }"
            @click="goEmbedTab(tab.path)"
          >
            {{ tab.label }}
          </button>
        </nav>
        <router-view v-slot="{ Component }">
          <component
            :is="Component"
            :key="$route.name"
          />
        </router-view>
      </el-main>
    </el-container>
  </el-container>
</template>

<script setup lang="ts">
import { computed, onMounted, onUnmounted, ref, watch } from 'vue'
import { useRoute, useRouter, type RouteRecordRaw } from 'vue-router'
import { useI18n } from 'vue-i18n'
import { ArrowDown } from '@element-plus/icons-vue'
import AppSidebar from '@/components/app-layout/AppSidebar.vue'
import FontSizeSwitcher from '@/components/app-layout/FontSizeSwitcher.vue'
import { asyncRoutes } from '@/router'
import { useConfigStore, useUserStore } from '@/store'
import { filterRoutesByAuthorities } from '@/utils/permission'
import { logoutApi } from '@/service/api/auth'
import { isHeaderHidden } from '@/utils/chrome'
import { ElMessageBox, ElMessage } from 'element-plus'

const route = useRoute()
const router = useRouter()
const { t, te, locale } = useI18n()
const userStore = useUserStore()
const configStore = useConfigStore()

const SIDEBAR_COLLAPSED_KEY = 'maps_sidebar_collapsed'
const isCollapsed = ref(sessionStorage.getItem(SIDEBAR_COLLAPSED_KEY) === '1')
const sidebarWidth = computed(() => (isCollapsed.value ? '5rem' : '12.8125rem'))

const sideMenus = computed(() => filterRoutesByAuthorities(asyncRoutes, userStore.authorities))

const getLabel = (record: RouteRecordRaw) => {
  const menuName = record.meta?.menuName
  if (!menuName) {
    const routeName = String(record.name || '')
    const menuKey = `menu.${routeName}`
    return routeName && te(menuKey) ? t(menuKey) : routeName
  }
  if (typeof menuName === 'string' && menuName.startsWith('menu.')) {
    return t(menuName)
  }
  return menuName as string
}

const breadcrumbs = computed(() => {
  return route.matched
    .filter(item => item.path && item.path !== '/layout')
    .map(item => ({
      path: item.path,
      label: getLabel(item),
    }))
})

const showHeader = computed(() => !isHeaderHidden(route.query as Record<string, unknown>))
const username = computed(() => userStore.username)
const localeLabel = computed(() => (locale.value === 'zh' ? '中文' : 'English'))

const flattenMenuLeaves = (list: RouteRecordRaw[]) => {
  const out: { path: string; name: string; label: string }[] = []
  list.forEach(record => {
    if (record.children?.length) {
      out.push(...flattenMenuLeaves(record.children as RouteRecordRaw[]))
      return
    }
    if (typeof record.path === 'string' && record.path.startsWith('/')) {
      out.push({
        path: record.path,
        name: String(record.name || ''),
        label: getLabel(record),
      })
    }
  })
  return out
}

const embedTabs = computed(() => flattenMenuLeaves(sideMenus.value))
const activeEmbedTab = computed(() => {
  const hit = embedTabs.value.find(tab => tab.path === route.path || tab.name === String(route.name))
  return hit?.path || route.path
})

const goEmbedTab = (path: string) => {
  if (path === route.path) return
  router.push({ path, query: route.query })
}

const toggleCollapse = () => {
  isCollapsed.value = !isCollapsed.value
}

watch(isCollapsed, collapsed => {
  sessionStorage.setItem(SIDEBAR_COLLAPSED_KEY, collapsed ? '1' : '0')
})

const changeLanguage = (lang: 'zh' | 'en') => {
  locale.value = lang
}

const handleUserCommand = async (command: string) => {
  if (command === 'logout') {
    try {
      await ElMessageBox.confirm(t('header.logoutConfirm.content'), t('header.logoutConfirm.title'), {
        confirmButtonText: t('common.confirm'),
        cancelButtonText: t('common.cancel'),
      })
      
      try {
        await logoutApi()
      } catch {
        /* 本地清会话即可 */
      }
      userStore.clearState()
      sessionStorage.clear()
      ElMessage.success('退出成功')
      router.push('/login')
    } catch {
      // 用户取消
    }
  }
}

const onParentMessage = (event: MessageEvent) => {
  if (event.origin !== window.location.origin) return
  if (event.source !== window.parent) return
  const data = event.data
  if (!data) return
  if (data.type === 'kanban:locale' && (data.locale === 'zh' || data.locale === 'en')) {
    locale.value = data.locale
    return
  }
  if (data.type === 'kanban:navigate' && data.hash) {
    const rawHash = String(data.hash).charAt(0) === '/' ? String(data.hash) : `/${data.hash}`
    const target = new URL(rawHash, window.location.origin)
    const allowedPaths = new Set(['/widgets', '/groups'])
    if (!allowedPaths.has(target.pathname) || route.path === target.pathname) return
    router.replace({
      path: target.pathname,
      query: { ...route.query, embed: '1' },
    })
  }
}

onMounted(() => {
  configStore.bootstrapRegion(window.__APP_CONFIG__?.regionData)
  window.addEventListener('message', onParentMessage)
})

onUnmounted(() => {
  window.removeEventListener('message', onParentMessage)
})
</script>

<style scoped lang="scss">
.app-shell {
  height: 100%;
  max-height: 100%;
  overflow: hidden;
  background: #f3f5f9;
}

.app-aside {
  transition: width 0.2s ease;
  box-shadow: 0.125rem 0 0.75rem rgba(15, 23, 42, 0.08);
  overflow: visible;
  z-index: 10;
}

.app-header {
  height: 3.5rem;
  display: flex;
  align-items: center;
  justify-content: space-between;
  background: #ffffff;
  border-bottom: 1px solid #e5e7eb;
  padding: 0 1.25rem;
}

.header-left {
  display: flex;
  align-items: center;
  gap: 1rem;
}

.header-right {
  display: flex;
  align-items: center;
  gap: 1rem;
}

.status-tag {
  border-radius: 6.25rem;
}

.lang-btn {
  font-size: 0.8125rem;
}

.user-info {
  display: flex;
  align-items: center;
  gap: 0.75rem;
}

.user-text {
  text-align: right;

  .welcome {
    font-size: 0.8125rem;
    font-weight: 600;
    color: #1e293b;
    line-height: 1.2;
  }

  .meta {
    font-size: 0.6875rem;
    color: #64748b;
  }
}

.app-main {
  display: flex;
  flex-direction: column;
  height: 100%;
  overflow: hidden;
}

.app-content {
  flex: 1;
  min-height: 0;
  padding: 1.25rem;
  overflow: auto;
  background: #f3f5f9;
}

.app-shell.is-embed .app-content {
  display: flex;
  flex-direction: column;
  padding: 0.75rem 1rem 1rem;
  overflow: hidden;
}

.app-shell.is-embed .embed-nav {
  flex: 0 0 auto;
  margin-top: 0;
}

.app-shell.is-embed .app-content > :last-child {
  flex: 1 1 auto;
  min-height: 0;
  overflow: hidden;
}

.embed-nav {
  display: flex;
  gap: 0.25rem;
  margin: -0.25rem 0 0.75rem;
}

.embed-nav button {
  border: 0;
  background: transparent;
  padding: 0.35rem 0.75rem;
  font-size: 0.875rem;
  color: #64748b;
  cursor: pointer;
  border-bottom: 2px solid transparent;
}

.embed-nav button.active {
  color: #1e293b;
  font-weight: 600;
  border-bottom-color: #364a68;
}
</style>
