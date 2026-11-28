import type { RouteLocationNormalizedLoaded, RouteRecordRaw } from 'vue-router'
import type { Authorities } from '@/types'

type PermissionRole = {
  key?: string
  value?: string
  resourceId?: string
  privilege?: string
}

const getRoleKey = (role: PermissionRole) => String(role?.key || role?.resourceId || '')
const getRoleValue = (role: PermissionRole) => String(role?.value || role?.privilege || 'read')

const hasPermissionValue = (
  authorities: Authorities | null | undefined,
  key: string,
  value: string
) => {
  if (!authorities || !key) return false
  const target = authorities[key]
  if (!target || typeof target !== 'object') return false
  const raw = target[value]
  return raw === '1' || raw === 1 || raw === true
}

export const hasRoutePermission = (
  route: Pick<RouteRecordRaw, 'meta'> | Pick<RouteLocationNormalizedLoaded, 'meta'>,
  authorities: Authorities | null | undefined
) => {
  const roles = (route.meta?.roles || []) as PermissionRole[]
  if (!Array.isArray(roles) || !roles.length) return true

  return roles.some(role => {
    const key = getRoleKey(role)
    const value = getRoleValue(role)
    return hasPermissionValue(authorities, key, value)
  })
}

export const hasMatchedPermissions = (
  matched: Array<{ meta: RouteRecordRaw['meta'] }>,
  authorities: Authorities | null | undefined
) => matched.every(record => hasRoutePermission(record, authorities))

export const filterRoutesByAuthorities = (
  routes: RouteRecordRaw[],
  authorities: Authorities | null | undefined
): RouteRecordRaw[] => {
  return routes.reduce<RouteRecordRaw[]>((acc, route) => {
    if (!hasRoutePermission(route, authorities)) return acc

    const hasChildren = Array.isArray(route.children) && route.children.length > 0
    const nextChildren = hasChildren
      ? filterRoutesByAuthorities(route.children as RouteRecordRaw[], authorities)
      : undefined

    if (hasChildren && (!nextChildren || nextChildren.length === 0)) {
      return acc
    }

    const nextRoute = { ...route } as RouteRecordRaw
    if (nextChildren) {
      Object.assign(nextRoute, { children: nextChildren })
    } else if ('children' in nextRoute) {
      delete (nextRoute as { children?: RouteRecordRaw[] }).children
    }
    acc.push(nextRoute)
    return acc
  }, [])
}

export const getFirstAccessiblePath = (
  routes: RouteRecordRaw[],
  authorities: Authorities | null | undefined
) => {
  const filtered = filterRoutesByAuthorities(routes, authorities)
  const queue = [...filtered]
  while (queue.length) {
    const route = queue.shift()!
    if (
      route.meta?.isMenu !== false &&
      typeof route.path === 'string' &&
      route.path.startsWith('/')
    ) {
      if (route.children?.length) {
        queue.unshift(...(route.children as RouteRecordRaw[]))
        continue
      }
      return route.path
    }
    if (route.children?.length) {
      queue.push(...(route.children as RouteRecordRaw[]))
    }
  }
  return ''
}
