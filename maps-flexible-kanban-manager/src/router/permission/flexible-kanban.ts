import { DataBoard } from '@element-plus/icons-vue'

export const routes = [
  {
    path: '/widgets',
    name: 'FlexibleKanban',
    meta: {
      menuName: 'menu.FlexibleKanban',
      icon: DataBoard,
      isMenu: true,
      roles: [{ key: 'FlexKanban', value: 'read' }],
    },
    children: [
      {
        path: '/widgets',
        alias: ['/flexiblekanban', '/flexiblekanban/widget-management', '/flexiblekanban/widgetmanagement'],
        name: 'WidgetManagement',
        component: () => import('@/views/flexible-kanban/WidgetManagement.vue'),
        meta: {
          menuName: 'menu.WidgetManagement',
          isMenu: true,
          roles: [{ key: 'FlexKanban_widget', value: 'read' }],
        },
      },
      {
        path: '/groups',
        alias: ['/flexiblekanban/widget-group', '/flexiblekanban/widgetgroup'],
        name: 'WidgetGroup',
        component: () => import('@/views/flexible-kanban/WidgetGroup.vue'),
        meta: {
          menuName: 'menu.WidgetGroup',
          isMenu: true,
          roles: [{ key: 'FlexKanban_wgroup', value: 'read' }],
        },
      },
    ],
  },
]
