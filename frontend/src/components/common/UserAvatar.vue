<template>
  <div class="user-avatar" :class="`user-avatar--${size}`">
    {{ initial }}
  </div>
</template>

<script setup>
import { computed } from 'vue'

/**
 * UserAvatar — 对应 Figma 表格「User Cell」中的圆形头像
 * 设计稿要求：简洁原生圆形 + 首字母，禁止使用外部随机人物照片
 */
const props = defineProps({
  name: { type: String, default: '' },
  size: { type: String, default: 'md' } // md = 32, sm = 28, lg = 36
})

const initial = computed(() => {
  const n = props.name?.trim() || ''
  if (!n) return '?'
  return n.charAt(0).toUpperCase()
})
</script>

<style scoped>
.user-avatar {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  border-radius: 50%;
  background: var(--rb-color-brand-primary);
  color: #fff;
  font-weight: var(--rb-weight-medium);
  flex-shrink: 0;
  user-select: none;
}

.user-avatar--md {
  width: 32px;
  height: 32px;
  font-size: var(--rb-font-component);
}

.user-avatar--sm {
  width: 28px;
  height: 28px;
  font-size: var(--rb-font-caption);
}

.user-avatar--lg {
  width: 36px;
  height: 36px;
  font-size: var(--rb-font-body);
}
</style>
