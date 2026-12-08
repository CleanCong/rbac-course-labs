<template>
  <div class="admin-layout">
    <!-- 顶部 Header（三页共用） -->
    <AppHeader />

    <!-- 主体：Sidebar + 主内容区 -->
    <div class="admin-body">
      <AppSidebar />
      <main class="admin-main">
        <div class="admin-main__inner">
          <AppBreadcrumb :items="breadcrumbItems" />

          <section class="page-header">
            <div class="page-header__text">
              <h1 class="page-title">{{ pageTitle }}</h1>
              <p class="page-desc">{{ pageDescription }}</p>
            </div>
            <!-- 页面级操作区（由各页按权限码填充） -->
            <div v-if="showActionsSlot" class="page-header__actions">
              <slot name="actions" />
            </div>
          </section>

          <!-- 页面内容 -->
          <div class="page-content">
            <router-view />
          </div>
        </div>
      </main>
    </div>
  </div>
</template>

<script setup>
/**
 * AdminLayout — 对应 Figma「System Layout / Desktop 1440」
 * 结构：Header(1440×64) + BodyRow[ Sidebar(240×836) | MainArea(1200×836, padding 32) ]
 *
 * 三个业务页面通过 <slot name="actions"> 注入自己的工具栏按钮，
 * Breadcrumb 与页面标题描述由路由 meta + props 提供，保证三页结构完全一致。
 */
import { computed } from 'vue'
import { useRoute } from 'vue-router'
import AppHeader from '@/components/layout/AppHeader.vue'
import AppSidebar from '@/components/layout/AppSidebar.vue'
import AppBreadcrumb from '@/components/layout/AppBreadcrumb.vue'

const route = useRoute()

const breadcrumbItems = computed(() => {
  const bc = route.meta.breadcrumb
  return Array.isArray(bc) && bc.length ? bc : [route.meta.title || '']
})

const pageTitle = computed(() => route.meta.title || '')

/** 页面描述取自路由 meta，保证三个业务页的标题区结构完全一致 */
const pageDescription = computed(() => route.meta.description || '')

/** 页面级操作按钮由路由 meta 指定是否需要显示（当前设计稿为预留区） */
const showActionsSlot = computed(() => Boolean(route.meta.hasActions))
</script>

<style scoped>
.admin-layout {
  display: flex;
  flex-direction: column;
  height: 100vh;
  background: var(--rb-color-bg-canvas);
  overflow: hidden;
}

.admin-body {
  flex: 1;
  display: flex;
  min-height: 0;
}

.admin-main {
  flex: 1;
  min-width: 0;
  background: var(--rb-color-bg-canvas);
  padding: var(--rb-main-padding);
  overflow-y: auto;
  overflow-x: hidden;
}

.admin-main__inner {
  max-width: var(--rb-content-width);
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: var(--rb-spacing-24);
}

.page-header {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: var(--rb-spacing-24);
  min-height: 61px;
}

.page-header__text {
  display: flex;
  flex-direction: column;
  gap: var(--rb-spacing-8);
  min-width: 0;
}

.page-title {
  font-size: var(--rb-font-page-title);
  font-weight: var(--rb-weight-semibold);
  color: var(--rb-color-text-primary);
  line-height: 1.3;
}

.page-desc {
  font-size: var(--rb-font-body);
  color: var(--rb-color-text-secondary);
  line-height: 1.4;
}

.page-header__actions {
  display: flex;
  align-items: center;
  gap: var(--rb-spacing-12);
  flex-shrink: 0;
}

.page-content {
  display: flex;
  flex-direction: column;
  gap: var(--rb-spacing-24);
  min-width: 0;
}
</style>