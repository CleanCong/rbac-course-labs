<template>
  <nav class="app-breadcrumb" aria-label="面包屑">
    <template v-for="(item, index) in items" :key="`${item}-${index}`">
      <span class="app-breadcrumb__item" :class="{ 'is-current': index === items.length - 1 }">
        {{ item }}
      </span>
      <el-icon v-if="index < items.length - 1" class="app-breadcrumb__sep" :size="12">
        <ArrowRight />
      </el-icon>
    </template>
  </nav>
</template>

<script setup>
/**
 * AppBreadcrumb — 对应 Figma「Breadcrumb」组件
 * 规格：gap 8，父级 13 Regular 次色，当前级 13 Medium 主色文字，分隔符 12px 箭头
 */
import { ArrowRight } from '@element-plus/icons-vue'

defineProps({
  items: { type: Array, default: () => [] }
})
</script>

<style scoped>
.app-breadcrumb {
  display: flex;
  align-items: center;
  gap: var(--rb-spacing-8);
  height: 32px;
}

.app-breadcrumb__item {
  font-size: var(--rb-font-component);
  color: var(--rb-color-text-secondary);
}

.app-breadcrumb__item.is-current {
  font-weight: var(--rb-weight-medium);
  color: var(--rb-color-text-primary);
}

.app-breadcrumb__sep {
  color: var(--rb-color-text-muted);
}
</style>