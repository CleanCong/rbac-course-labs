<template>
  <div class="status-badge" :class="`status-badge--${tone}`">
    <slot>{{ label }}</slot>
  </div>
</template>

<script setup>
/**
 * StatusBadge — 对应 Figma「Status Badge」/「User Status Badge」/「Audit Result Badge」
 * 规格：padding 8，圆角 10，字号 11 Medium，白字，色随状态
 * tone: success | warning | danger | info | subtle（角色标签用 subtle）
 */
defineProps({
  label: { type: String, default: '' },
  tone: {
    type: String,
    default: 'success',
    validator: (v) => ['success', 'warning', 'danger', 'info', 'subtle'].includes(v)
  }
})
</script>

<style scoped>
.status-badge {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  padding: 8px;
  border-radius: var(--rb-radius-10);
  font-size: 11px;
  font-weight: var(--rb-weight-medium);
  line-height: 1;
  color: #fff;
  white-space: nowrap;
}

.status-badge--success {
  background: var(--rb-color-status-success);
}
.status-badge--warning {
  background: var(--rb-color-status-warning);
}
.status-badge--danger {
  background: var(--rb-color-status-danger);
}
.status-badge--info {
  background: var(--rb-color-status-info);
}

/* 角色标签：subtle 底 + 主色字 */
.status-badge--subtle {
  background: var(--rb-color-brand-subtle);
  color: var(--rb-color-brand-primary);
}
</style>