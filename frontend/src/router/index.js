/**
 * 路由配置与全局守卫
 * -------------------------------------------------------------------------
 * 守卫职责（不做真正的授权决策，权限安全由后端代理层负责）：
 *   1. 登录页允许匿名访问
 *   2. 未登录访问受保护页面 → 跳转登录页，并保留 redirect 参数
 *   3. 登录成功后回到 redirect 指向的原目标页
 *   4. Token 失效（无 token）时清理认证状态
 */
import { createRouter, createWebHistory } from 'vue-router'
import { ElMessage } from 'element-plus'
import { useAuthStore } from '@/stores/auth'
import { PAGE_PERMISSIONS, firstAccessiblePath } from '@/utils/permission'

const routes = [
  {
    path: '/login',
    name: 'Login',
    component: () => import('@/views/Login.vue'),
    meta: { title: '登录', public: true }
  },
  {
    path: '/',
    component: () => import('@/layouts/AdminLayout.vue'),
    redirect: '/users',
    children: [
      {
        path: 'users',
        name: 'UserManagement',
        component: () => import('@/views/UserManagement.vue'),
        meta: {
          title: '用户管理',
          description: '管理系统用户、账号状态及其角色分配。',
          breadcrumb: ['权限管理', '用户管理'],
          menuKey: 'users',
          permission: PAGE_PERMISSIONS.USERS
        }
      },
      {
        path: 'roles',
        name: 'RoleManagement',
        component: () => import('@/views/RoleManagement.vue'),
        meta: {
          title: '角色管理',
          description: '管理系统角色及其权限配置，控制不同角色可访问的功能范围。',
          breadcrumb: ['权限管理', '角色管理'],
          menuKey: 'roles',
          permission: PAGE_PERMISSIONS.ROLES
        }
      },
      {
        path: 'permissions',
        name: 'PermissionTree',
        component: () => import('@/views/PermissionTree.vue'),
        meta: {
          title: '权限树',
          description: '以树形结构展示系统菜单与操作权限，数据来自后端组合模式。',
          breadcrumb: ['权限管理', '权限树'],
          menuKey: 'permissions',
          permission: PAGE_PERMISSIONS.PERMISSIONS
        }
      },
      {
        path: 'audit',
        name: 'AuditLog',
        component: () => import('@/views/AuditLog.vue'),
        meta: {
          title: '审计日志',
          description: '记录和追踪系统中的关键操作，帮助管理员审查用户行为及系统变更。',
          breadcrumb: ['权限管理', '审计日志'],
          menuKey: 'audit',
          permission: PAGE_PERMISSIONS.AUDIT
        }
      },
      {
        path: 'overview',
        name: 'Overview',
        component: () => import('@/views/Overview.vue'),
        meta: {
          title: '工作概览',
          description: '统一入口，快速进入权限管理的各个模块。',
          breadcrumb: ['工作台', '工作概览'],
          menuKey: 'overview'
        }
      }
    ]
  },
  {
    path: '/:pathMatch(.*)*',
    redirect: '/users'
  }
]

const router = createRouter({
  history: createWebHistory(),
  routes
})

router.beforeEach((to) => {
  const auth = useAuthStore()

  // 已登录用户访问登录页 → 回到第一个有权限的页面
  if (to.path === '/login' && auth.isLoggedIn) {
    return { path: firstAccessiblePath(auth.permissions) }
  }

  // 公开页面直接放行
  if (to.meta.public) {
    return true
  }

  // 未登录：清理可能残留的无效状态，并跳转登录页（保留 redirect）
  if (!auth.isLoggedIn) {
    auth.resetAuth()
    return {
      path: '/login',
      query: to.fullPath !== '/' ? { redirect: to.fullPath } : {}
    }
  }

  // 页面级权限：前端只做 UI 拦截与提示，真正的授权仍在实验五后端代理层
  if (to.meta.permission && !auth.can(to.meta.permission)) {
    ElMessage.warning('无权限访问该页面')
    return { path: '/overview' }
  }

  return true
})

router.afterEach((to) => {
  const base = 'RBAC Access Console'
  document.title = to.meta.title ? `${to.meta.title} · ${base}` : base
})

export default router
