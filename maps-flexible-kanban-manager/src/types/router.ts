import type { Component } from 'vue'
import type { Router, RouteRecordRaw } from 'vue-router'

export interface Role {
  key?: string
  value?: string
  privilege?: string
  resourceId?: string
}

export type Authorities = {
  [key: string]: {
    [key: string]: string | number | boolean
  }
} | null

export interface RouteModel {
  id: string
  path: string
  name: string
  title: string
  parentName?: string
  component?: Component | (() => Promise<unknown>)
  redirect?: string | null
  meta: RouteMeta
  children?: RouteModel[] | null
}

export type PermissionRoute = RouteRecordRaw
export interface DynamicRouteOptions {
  getAuthorities: () => Promise<Authorities>
  loginPath: string
  router: Router
  layoutRoute: RouteRecordRaw
  permissionRoutes: PermissionRoute[]
  component?: Component | (() => Promise<unknown>)
  getDynamicRoutes: () => Promise<RouteModel[]>
}

export interface SetRoutesOptions {
  permissionRoutes: RouteRecordRaw[]
  getDynamicRoutes: () => Promise<RouteModel[]>
  getAuthorities: () => Promise<Authorities>
}

export interface RouteMeta {
  title?: string
  iconName?: string
  showInMenu?: boolean
  keepAlive?: boolean
  roles?: Role[]
  order?: number
  level?: number
  parentName?: string
}
