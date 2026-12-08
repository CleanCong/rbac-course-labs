<template>
  <aside class="app-sidebar">
    <div class="sidebar-scroll">
      <nav class="sidebar-nav">
        <div v-for="group in visibleGroups" :key="group.label" class="menu-group">
          <p class="menu-group__label">{{ group.label }}</p>
          <router-link
            v-for="item in group.items"
            :key="item.key"
            :to="item.path"
            class="menu-item"
            :class="{ 'is-active': activeKey === item.key }"
          >
            <el-icon class="menu-item__icon" :size="16">
              <component :is="item.icon" />
            </el-icon>
            <span class="menu-item__label">{{ item.label }}</span>
          </router-link>
        </div>
      </nav>
    </div>

    <div class="sidebar-footer">
      <span class="sidebar-footer__divider" />
      <p class="sidebar-footer__text">RBAC Access Console · v1.0.0</p>
    </div>
  </aside>
</template>

<script setup>
/**
 * AppSidebar — 对应 Figma「Sidebar」+「Sidebar Menu Item」组件集
 * 规格：宽 240，白底，内边距 16，菜单项 208×40，图标 16 + gap 12
 * 分组：工作台 / 权限管理（不额外增加未要求的业务入口）
 * Active：subtle 底 + 主色文字；Hover：canvas 底 + 主色文字
 */
import { computed } from 'vue'
import { useRoute } from 'vue-router'
import { Odometer, User, Lock, Key, Document } from '@element-plus/icons-vue'
import { PAGE_PERMISSIONS } from '@/utils/permission'
import { useAuthStore } from '@/stores/auth'

const route = useRoute()
const auth = useAuthStore()

const menuGroups = [
  {
    label: '工作台',
    items: [{ key: 'overview', label: '工作概览', path: '/overview', icon: Odometer }]
  },
  {
    label: '权限管理',
    items: [
      { key: 'users', label: '用户管理', path: '/users', icon: User, permission: PAGE_PERMISSIONS.USERS },
      { key: 'roles', label: '角色管理', path: '/roles', icon: Lock, permission: PAGE_PERMISSIONS.ROLES },
      { key: 'permissions', label: '权限树', path: '/permissions', icon: Key, permission: PAGE_PERMISSIONS.PERMISSIONS },
      { key: 'audit', label: '审计日志', path: '/audit', icon: Document, permission: PAGE_PERMISSIONS.AUDIT }
    ]
  }
]

/** 只展示当前账号有权限进入的菜单，避免点进去再被守卫弹回 */
const visibleGroups = computed(() =>
  menuGroups
    .map((group) => ({
      ...group,
      items: group.items.filter((item) => !item.permission || auth.can(item.permission))
    }))
    .filter((group) => group.items.length > 0)
)

const activeKey = computed(() => route.meta.menuKey || '')
</script>

<style scoped>
.app-sidebar {
  width: var(--rb-sidebar-width);
  flex-shrink: 0;
  background: var(--rb-color-bg-surface);
  border-right: 1px solid var(--rb-color-border-default);
  display: flex;
  flex-direction: column;
  justify-content: space-between;
  padding: var(--rb-spacing-16);
  padding-bottom: 0;
  overflow: hidden;
}

.sidebar-scroll {
  flex: 1;
  overflow-y: auto;
  overflow-x: hidden;
}

.sidebar-nav {
  display: flex;
  flex-direction: column;
  gap: var(--rb-spacing-8);
}

.menu-group {
  display: flex;
  flex-direction: column;
  gap: var(--rb-spacing-4);
}

.menu-group__label {
  font-size: 11px;
  font-weight: var(--rb-weight-medium);
  color: var(--rb-color-text-secondary);
  padding: var(--rb-spacing-8) var(--rb-spacing-12) var(--rb-spacing-4);
}

.menu-item {
  display: flex;
  align-items: center;
  gap: var(--rb-spacing-12);
  height: 40px;
  padding: 0 var(--rb-spacing-12);
  border-radius: var(--rb-radius-8);
  color: var(--rb-color-text-secondary);
  font-size: var(--rb-font-body);
  font-weight: var(--rb-weight-medium);
  transition: background-color 0.15s ease, color 0.15s ease;
}

.menu-item:hover {
  background: var(--rb-color-bg-canvas);
  color: var(--rb-color-text-primary);
}

.menu-item.is-active {
  background: var(--rb-color-brand-subtle);
  color: var(--rb-color-text-primary);
}

.menu-item.is-active .menu-item__icon {
  color: var(--rb-color-brand-primary);
}

.menu-item__icon {
  flex-shrink: 0;
  color: inherit;
}

.menu-item__label {
  white-space: nowrap;
}

.sidebar-footer {
  padding: var(--rb-spacing-16) 0 var(--rb-spacing-16);
  display: flex;
  flex-direction: column;
  gap: var(--rb-spacing-8);
}

.sidebar-footer__divider {
  height: 1px;
  background: var(--rb-color-border-default);
}

.sidebar-footer__text {
  font-size: 11px;
  color: var(--rb-color-text-secondary);
}
</style>