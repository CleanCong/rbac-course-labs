<template>
  <header class="app-header">
    <div class="app-header__inner">
      <!-- 左侧：品牌 + 系统标识 -->
      <div class="app-header__left">
        <div class="brand-area">
          <div class="brand-logo">
            <el-icon :size="18"><Lock /></el-icon>
          </div>
          <span class="brand-name">RBAC Access Console</span>
        </div>
        <div class="system-area">
          <span class="system-divider" />
          <span class="system-label">RBAC 演示</span>
        </div>
      </div>

      <!-- 右侧：通知 + 用户菜单 -->
      <div class="app-header__right">
        <button class="icon-button" type="button" aria-label="通知">
          <el-icon :size="18"><Bell /></el-icon>
        </button>
        <UserMenu />
      </div>
    </div>
    <div class="app-header__divider" />
  </header>
</template>

<script setup>
/**
 * AppHeader — 对应 Figma「Header」组件
 * 规格：高 64，内容区高 63 + 1px 分隔线；左右内边距 24
 * 左侧：Brand Logo（56×56 主色圆角方块 + 图标）+ 产品名 + 系统标识
 * 右侧：通知按钮（36×36）+ User Menu
 */
import { Bell, Lock } from '@element-plus/icons-vue'
import UserMenu from './UserMenu.vue'
</script>

<style scoped>
.app-header {
  height: var(--rb-header-height);
  background: var(--rb-color-bg-surface);
  flex-shrink: 0;
  position: relative;
  z-index: 20;
}

.app-header__inner {
  height: 63px;
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 0 var(--rb-spacing-24);
}

.app-header__left {
  display: flex;
  align-items: center;
  gap: var(--rb-spacing-24);
}

.brand-area {
  display: flex;
  align-items: center;
  gap: var(--rb-spacing-12);
}

.brand-logo {
  width: 32px;
  height: 32px;
  border-radius: var(--rb-radius-8);
  background: var(--rb-color-brand-primary);
  color: #fff;
  display: flex;
  align-items: center;
  justify-content: center;
}

.brand-name {
  font-size: var(--rb-font-section);
  font-weight: var(--rb-weight-semibold);
  color: var(--rb-color-text-primary);
  white-space: nowrap;
}

.system-area {
  display: flex;
  align-items: center;
  gap: var(--rb-spacing-8);
}

.system-divider {
  width: 1px;
  height: 16px;
  background: var(--rb-color-border-default);
}

.system-label {
  font-size: var(--rb-font-component);
  color: var(--rb-color-text-secondary);
  white-space: nowrap;
}

.app-header__right {
  display: flex;
  align-items: center;
  gap: var(--rb-spacing-16);
}

.icon-button {
  width: 36px;
  height: 36px;
  display: flex;
  align-items: center;
  justify-content: center;
  border: 1px solid var(--rb-color-border-default);
  border-radius: var(--rb-radius-8);
  background: var(--rb-color-bg-surface);
  color: var(--rb-color-text-secondary);
  cursor: pointer;
  transition: border-color 0.15s ease, color 0.15s ease;
}

.icon-button:hover {
  border-color: var(--rb-color-brand-primary);
  color: var(--rb-color-brand-primary);
}

.app-header__divider {
  height: 1px;
  background: var(--rb-color-border-default);
}
</style>