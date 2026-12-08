<template>
  <div class="overview">
    <div class="overview__card">
      <h2 class="overview__title">概览</h2>
      <p class="overview__desc">
        RBAC Access Console 提供统一的身份、角色与权限管理能力。下列入口按当前账号的权限码显示，没有权限的模块不会出现。
      </p>
      <div class="overview__grid">
        <router-link
          v-for="item in entries"
          :key="item.path"
          :to="item.path"
          class="overview__link"
        >
          <span class="overview__link-title">{{ item.title }}</span>
          <span class="overview__link-desc">{{ item.desc }}</span>
        </router-link>
      </div>
    </div>
  </div>
</template>

<script setup>
/**
 * Overview — 工作概览（骨架页）
 * 设计稿的 System Layout 中工作概览为一级菜单，本页提供入口导航，
 * 不额外虚构业务功能（实验未要求具体内容）。
 * 入口按权限码过滤，与路由守卫保持同一套判断。
 */
import { computed } from 'vue'
import { useAuthStore } from '@/stores/auth'
import { PAGE_PERMISSIONS } from '@/utils/permission'

const auth = useAuthStore()

const entries = computed(() =>
  [
    {
      path: '/users',
      title: '用户管理',
      desc: '管理系统用户、账号状态及其角色分配',
      permission: PAGE_PERMISSIONS.USERS
    },
    {
      path: '/roles',
      title: '角色管理',
      desc: '管理系统角色及其权限配置',
      permission: PAGE_PERMISSIONS.ROLES
    },
    {
      path: '/permissions',
      title: '权限树',
      desc: '查看系统菜单与操作权限的树形结构',
      permission: PAGE_PERMISSIONS.PERMISSIONS
    },
    {
      path: '/audit',
      title: '审计日志',
      desc: '记录和追踪系统中的关键操作',
      permission: PAGE_PERMISSIONS.AUDIT
    }
  ].filter((item) => auth.can(item.permission))
)
</script>

<style scoped>
.overview__card {
  display: flex;
  flex-direction: column;
  gap: var(--rb-spacing-16);
  padding: var(--rb-spacing-32);
  background: var(--rb-color-bg-surface);
  border: 1px solid var(--rb-color-border-default);
  border-radius: var(--rb-radius-12);
}

.overview__title {
  font-size: var(--rb-font-section);
  font-weight: var(--rb-weight-semibold);
  color: var(--rb-color-text-primary);
}

.overview__desc {
  font-size: var(--rb-font-body);
  color: var(--rb-color-text-secondary);
  line-height: 1.6;
  max-width: 720px;
}

.overview__grid {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(220px, 1fr));
  gap: var(--rb-spacing-16);
}

.overview__link {
  display: flex;
  flex-direction: column;
  gap: var(--rb-spacing-8);
  padding: var(--rb-spacing-16);
  border: 1px solid var(--rb-color-border-default);
  border-radius: var(--rb-radius-8);
  background: var(--rb-color-bg-canvas);
  transition: border-color 0.15s ease;
}

.overview__link:hover {
  border-color: var(--rb-color-brand-primary);
}

.overview__link-title {
  font-size: var(--rb-font-body);
  font-weight: var(--rb-weight-medium);
  color: var(--rb-color-text-primary);
}

.overview__link-desc {
  font-size: var(--rb-font-caption);
  color: var(--rb-color-text-secondary);
  line-height: 1.5;
}
</style>
