import { createRouter, createWebHashHistory, type RouteRecordRaw } from 'vue-router'
import { ElMessage } from 'element-plus'
import { useUserStore } from '@/store'
import { getFirstAccessiblePath, hasMatchedPermissions } from '@/utils/permission'
import { adoptViewerSession } from '@/utils/viewerSession'
import { getPostLoginLocation } from '@/utils/authNavigation'

const permissionModules = import.meta.glob<{ routes: RouteRecordRaw[] }>('./permission/*.ts', {
  eager: true,
})

const topMenuOrder = [
  '/widgets',
]

const getRouteOrder = (route: RouteRecordRaw) => {
  const index = topMenuOrder.findIndex(item => route.path === item)
  return index === -1 ? Number.MAX_SAFE_INTEGER : index
}

export const asyncRoutes: RouteRecordRaw[] = []
Object.values(permissionModules).forEach(module => {
  if (module.routes) {
    asyncRoutes.push(...module.routes)
  }
})

asyncRoutes.sort((a, b) => getRouteOrder(a) - getRouteOrder(b))

const routes: RouteRecordRaw[] = [
  {
    path: '/',
    redirect: '/login',
  },
  {
    path: '/login',
    name: 'Login',
    component: () => import('@/views/login/Index.vue'),
  },
  {
    path: '/layout',
    name: 'Layout',
    component: () => import('@/views/layout/LayoutPage.vue'),
    redirect: '/widgets',
    children: asyncRoutes,
  },
]

const router = createRouter({
  history: createWebHashHistory(),
  routes,
})

const loginPath = '/login'
const whiteList = [loginPath]
let hasShownPermissionWarning = false

router.beforeEach((to, _from, next) => {
  const userStore = useUserStore()
  adoptViewerSession(userStore)
  const token = userStore.token || sessionStorage.getItem('accessToken') || sessionStorage.getItem('token') || ''
  const isLogin = !!token

  if (whiteList.includes(to.path)) {
    if (isLogin) {
      const firstPath = getFirstAccessiblePath(asyncRoutes, userStore.authorities)
      if (firstPath) {
        next(getPostLoginLocation(to.query as Record<string, unknown>, firstPath))
      } else {
        next()
      }
      return
    }
    next()
    return
  }

  if (!isLogin) {
    next({
      path: loginPath,
      query: {
        ...to.query,
        redirect: to.fullPath,
      },
    })
    return
  }

  const allowed = hasMatchedPermissions(to.matched, userStore.authorities)
  if (!allowed) {
    if (!hasShownPermissionWarning) {
      hasShownPermissionWarning = true
      ElMessage.warning('当前账号无该页面访问权限')
      setTimeout(() => {
        hasShownPermissionWarning = false
      }, 1200)
    }
    const firstPath = getFirstAccessiblePath(asyncRoutes, userStore.authorities)
    next(firstPath || loginPath)
    return
  }

  next()
})

export default router
