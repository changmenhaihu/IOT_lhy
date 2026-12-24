import { createRouter, createWebHistory, type RouteRecordRaw } from 'vue-router'
import { useAuthStore } from '@/stores/auth'
import { hasAnyPerm } from '@/utils/perm'

declare module 'vue-router' {
  interface RouteMeta {
    title?: string
    perm?: string
    perms?: string[]
    group?: string
    icon?: string
    hidden?: boolean
  }
}

export const routes: RouteRecordRaw[] = [
  {
    path: '/login',
    name: 'login',
    component: () => import('@/views/LoginView.vue'),
    meta: { title: '登录', hidden: true },
  },
  {
    path: '/',
    component: () => import('@/layouts/AppLayout.vue'),
    redirect: '/dashboard',
    children: [
      {
        path: 'dashboard',
        name: 'dashboard',
        component: () => import('@/views/DashboardView.vue'),
        meta: {
          title: '实时看板',
          group: '监控中心',
          icon: 'Monitor',
          perms: ['device:view', 'data:view', 'command:query'],
        },
      },
      {
        path: 'devices',
        name: 'devices',
        component: () => import('@/views/PlaceholderView.vue'),
        meta: { title: '设备管理', group: '监控中心', icon: 'Cpu', perm: 'device:view' },
      },
      {
        path: 'commands',
        name: 'commands',
        component: () => import('@/views/PlaceholderView.vue'),
        meta: { title: '指令中心', group: '运维中心', icon: 'Promotion', perm: 'command:query' },
      },
      {
        path: 'dead-letters',
        name: 'dead-letters',
        component: () => import('@/views/PlaceholderView.vue'),
        meta: { title: '死信管理', group: '运维中心', icon: 'Warning', perm: 'deadletter:view' },
      },
      {
        path: 'audit/logs',
        name: 'audit-logs',
        component: () => import('@/views/PlaceholderView.vue'),
        meta: { title: '审计日志', group: '系统管理', icon: 'Document', perm: 'log:view' },
      },
      {
        path: 'system/users',
        name: 'system-users',
        component: () => import('@/views/PlaceholderView.vue'),
        meta: { title: '用户管理', group: '系统管理', icon: 'User', perm: 'user:view' },
      },
      {
        path: 'system/roles',
        name: 'system-roles',
        component: () => import('@/views/PlaceholderView.vue'),
        meta: { title: '角色权限', group: '系统管理', icon: 'Lock', perm: 'role:view' },
      },
      {
        path: '403',
        name: 'forbidden',
        component: () => import('@/views/ForbiddenView.vue'),
        meta: { title: '无访问权限', hidden: true },
      },
    ],
  },
  { path: '/:pathMatch(.*)*', redirect: '/dashboard' },
]

const router = createRouter({
  history: createWebHistory(),
  routes,
})

router.beforeEach(async (to) => {
  const auth = useAuthStore()
  if (to.path === '/login') {
    if (auth.isAuthenticated) return '/dashboard'
    return true
  }
  if (!auth.isAuthenticated) {
    return { path: '/login', query: { redirect: to.fullPath } }
  }
  if (!auth.initialized) {
    try {
      await auth.fetchMe()
    } catch {
      return { path: '/login', query: { redirect: to.fullPath } }
    }
  }
  const required = to.meta.perm ? [to.meta.perm] : (to.meta.perms ?? [])
  if (!hasAnyPerm(required)) {
    return '/403'
  }
  return true
})

export default router
