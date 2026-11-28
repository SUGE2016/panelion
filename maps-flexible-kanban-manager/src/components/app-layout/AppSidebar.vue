<template>
  <div
    class="app-sidebar"
    :class="{ collapsed }"
  >
    <div class="sidebar-header">
      <div class="brand">
        <div
          class="brand-mark"
          title="柔性看板"
        >
          <img
            src="@/assets/imgs/kanban-logo.svg"
            alt="柔性看板"
          >
        </div>
        <div
          v-if="!collapsed"
          class="brand-copy"
        >
          <div class="brand-title">
            柔性看板
          </div>
          <div class="brand-sub">
            管理系统
          </div>
        </div>
      </div>
      <div
        class="collapse-btn"
        @click="emit('toggle')"
      >
        <el-icon>
          <Expand v-if="collapsed" />
          <Fold v-else />
        </el-icon>
      </div>
    </div>

    <el-menu
      class="sidebar-menu"
      :class="{ collapsed }"
      :default-active="activeMenu"
      :collapse="collapsed"
      :collapse-transition="false"
      :default-openeds="openedMenus"
      :unique-opened="true"
      router
    >
      <template
        v-for="item in normalizedMenus"
        :key="item.path"
      >
        <el-sub-menu
          v-if="item.children && item.children.length"
          :index="item.path"
        >
          <template #title>
            <el-icon v-if="item.meta?.icon">
              <component :is="item.meta.icon" />
            </el-icon>
            <span>{{ getMenuName(item) }}</span>
          </template>
          <el-menu-item
            v-for="child in item.children"
            :key="child.path"
            :index="child.path"
          >
            <span>{{ getMenuName(child) }}</span>
          </el-menu-item>
        </el-sub-menu>

        <el-menu-item
          v-else
          :index="item.path"
        >
          <el-icon v-if="item.meta?.icon">
            <component :is="item.meta.icon" />
          </el-icon>
          <span>{{ getMenuName(item) }}</span>
        </el-menu-item>
      </template>
    </el-menu>

    <!-- 侧边栏底部版本号展示 -->
    <div class="sidebar-footer">
      <div
        v-if="!collapsed"
        class="version-content"
      >
        <span class="version-label">Version</span>
        <span class="version-val">{{ version }}</span>
      </div>
      <div
        v-else
        class="version-collapsed"
        :title="`Version: ${version}`"
      >
        {{ version }}
      </div>
    </div>
  </div>
</template>

<script setup lang="ts">
import { computed } from 'vue'
import { useRoute, type RouteRecordRaw } from 'vue-router'
import { useI18n } from 'vue-i18n'
import { Expand, Fold } from '@element-plus/icons-vue'
import { useConfigStore } from '@/store'

interface Props {
  menus: RouteRecordRaw[]
  collapsed: boolean
}

const props = defineProps<Props>()
const emit = defineEmits<{
  (event: 'toggle'): void
}>()

const route = useRoute()
const { t } = useI18n()
const configStore = useConfigStore()
const version = computed(() => configStore.version)

const activeMenu = computed(() => {
  const current = route.matched[route.matched.length - 1]
  const active = current?.meta?.activeMenu
  return typeof active === 'string' && active ? active : route.path
})

const getMenuName = (menu: RouteRecordRaw) => {
  const menuName = menu.meta?.menuName
  if (!menuName) return menu.name
  if (typeof menuName === 'string' && menuName.startsWith('menu.')) {
    return t(menuName)
  }
  return menuName
}

const normalizeMenus = (routes: RouteRecordRaw[]): RouteRecordRaw[] => {
  return routes
    .filter(route => route.meta?.isMenu !== false)
    .map(route => ({
      ...route,
      children: route.children ? normalizeMenus(route.children) : [],
    }))
}

const normalizedMenus = computed(() => normalizeMenus(props.menus))

const openedMenus = computed(() => {
  return route.matched
    .filter(record => record.path && record.path !== '/layout')
    .map(record => record.path)
})
</script>

<style scoped lang="scss">
.app-sidebar {
  position: relative;
  display: flex;
  flex-direction: column;
  height: 100%;
  background: #344d73;
  color: #e5e7eb;
}

.sidebar-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 0.5rem;
  height: 3.75rem;
  padding: 0.75rem 0.875rem;
  border-bottom: 1px solid rgba(255, 255, 255, 0.08);
}

.brand {
  display: flex;
  align-items: center;
  min-width: 0;
  gap: 0.625rem;
  font-weight: 600;
  color: #ffffff;
}

.brand-mark {
  flex-shrink: 0;
  width: 2rem;
  height: 2rem;
  display: flex;
  align-items: center;
  justify-content: center;
  border-radius: 0.5rem;
  background: linear-gradient(180deg, #5a7aaa 0%, #2a4063 100%);
  box-shadow:
    0 0 0 1px rgba(255, 255, 255, 0.12),
    0 0.35rem 0.85rem rgba(8, 16, 32, 0.35),
    0 0 0.75rem rgba(120, 168, 232, 0.28),
    inset 0 1px 0 rgba(255, 255, 255, 0.22);
}

.brand-mark img {
  width: 1.25rem;
  height: 1.25rem;
  display: block;
}

.brand-copy {
  display: flex;
  flex-direction: column;
  justify-content: center;
  gap: 0.125rem;
  min-width: 0;
}

.brand-title,
.brand-sub {
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.brand-title {
  font-size: 0.9375rem;
  line-height: 1.2;
  letter-spacing: 0.04em;
}

.brand-sub {
  font-size: 0.75rem;
  font-weight: 400;
  line-height: 1.2;
  color: rgba(165, 186, 220, 0.88);
  letter-spacing: 0.08em;
}

.collapse-btn {
  width: 1.25rem;
  height: 1.25rem;
  padding: 0;
  border-radius: 0.125rem;
  color: #ffffff;
  cursor: pointer;

  :deep(.el-icon) {
    font-size: 1.375rem;
  }
}

:deep(.sidebar-menu) {
  border-right: none;
  background: transparent;
}

:deep(.el-menu) {
  flex: 1;
  background: transparent;
}

:deep(.el-menu-item),
:deep(.el-sub-menu__title) {
  height: 3.125rem;
  line-height: 3.125rem;
  margin: 0;
  padding-left: 1.125rem !important;
  border-radius: 0;
  font-size: 0.875rem;
  font-weight: 500;
  color: rgba(255, 255, 255, 0.85);

  .el-icon {
    margin-right: 1rem;
    font-size: 1.125rem;
    color: rgba(255, 255, 255, 0.95);
  }
}

:deep(.el-menu-item.is-active) {
  background: rgba(114, 139, 176, 0.52);
  color: #ffffff;
  font-weight: 600;
}

:deep(.el-sub-menu.is-active > .el-sub-menu__title) {
  color: #ffffff;

  .el-icon {
    color: rgba(255, 255, 255, 0.95) !important;
  }
}

:deep(.el-sub-menu__icon-arrow) {
  right: 1rem;
  font-size: 1.125rem;
  color: rgba(255, 255, 255, 0.9);
}

:deep(.el-menu-item:hover),
:deep(.el-sub-menu__title:hover) {
  background: rgba(114, 139, 176, 0.36);
}

:deep(.el-sub-menu .el-menu-item) {
  padding-left: 3.625rem !important;
}

.collapsed {
  .sidebar-header {
    height: 5.25rem;
    padding: 0.625rem 0.375rem;
    flex-direction: column;
    justify-content: center;
    gap: 0.375rem;
  }

  .brand-mark {
    width: 2.25rem;
    height: 2.25rem;
  }

  .brand-mark img {
    width: 1.375rem;
    height: 1.375rem;
  }

  :deep(.sidebar-menu.el-menu--collapse) {
    width: 5rem;
  }

  :deep(.el-menu-item),
  :deep(.el-sub-menu__title) {
    justify-content: center;
    padding: 0 !important;
    height: 3.125rem;
    line-height: 3.125rem;

    .el-icon {
      margin: 0;
      font-size: 1.25rem;
      color: rgba(255, 255, 255, 0.88);
    }
  }

  :deep(.el-menu-item.is-active),
  :deep(.el-sub-menu.is-active > .el-sub-menu__title) {
    background: rgba(255, 255, 255, 0.12);
    color: #ffffff;
    font-weight: 600;

    .el-icon {
      color: #ffffff;
    }
  }

  :deep(.el-sub-menu__icon-arrow),
  :deep(.el-menu--collapse .el-sub-menu__title span),
  :deep(.el-menu--collapse .el-menu-item span) {
    display: none;
  }
}

.sidebar-footer {
  flex-shrink: 0;
  border-top: 1px solid rgba(255, 255, 255, 0.08);
  padding: 0.75rem 1rem;
  background: rgba(255, 255, 255, 0.02);
  display: flex;
  justify-content: center;
  align-items: center;
  transition: all 0.3s ease;

  .version-content {
    display: flex;
    justify-content: space-between;
    align-items: center;
    width: 100%;
    font-size: 0.75rem;
    color: rgba(255, 255, 255, 0.45);

    .version-val {
      font-weight: 600;
      color: rgba(255, 255, 255, 0.85);
      background: rgba(255, 255, 255, 0.08);
      padding: 0.125rem 0.375rem;
      border-radius: 0.25rem;
    }
  }

  .version-collapsed {
    font-size: 0.625rem;
    font-weight: 600;
    color: rgba(255, 255, 255, 0.55);
    background: rgba(255, 255, 255, 0.06);
    padding: 0.125rem 0.1875rem;
    border-radius: 0.1875rem;
    text-align: center;
    width: 100%;
    overflow: hidden;
    text-overflow: ellipsis;
    white-space: nowrap;
  }
}

// 侧边栏折叠时调整底部边距
.app-sidebar.collapsed {
  .sidebar-footer {
    padding: 0.5rem 0.125rem;
  }
}
</style>

<style lang="scss">
/* 全局覆盖 Element Plus 侧边栏菜单样式，防止子菜单激活时图标因继承变暗变透明 */
.app-sidebar {
  .el-sub-menu.is-active > .el-sub-menu__title,
  .el-sub-menu.is-opened > .el-sub-menu__title,
  .el-sub-menu__title:hover {
    color: #ffffff !important;

    .el-icon, i, svg {
      color: rgba(255, 255, 255, 0.95) !important;
      fill: rgba(255, 255, 255, 0.95) !important;
    }
  }
}
</style>
