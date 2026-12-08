<template>
  <button
    :type="type"
    class="base-button"
    :class="[`base-button--${variant}`, { 'is-loading': loading, 'is-block': block }]"
    :disabled="disabled || loading"
    @click="$emit('click', $event)"
  >
    <span v-if="loading" class="base-button__spinner" aria-hidden="true" />
    <slot />
  </button>
</template>

<script setup>
/**
 * BaseButton — 对应 Figma「Button」组件集
 * 变体：Primary / Secondary / Danger / Disabled
 * 规格：高度 44（默认）/ 40（sm），内边距 12×16，圆角 8，字号 14 Medium
 * 新增：loading 态（Figma「Button / Loading」组件）
 */
defineProps({
  variant: {
    type: String,
    default: 'primary',
    validator: (v) => ['primary', 'secondary', 'danger', 'disabled'].includes(v)
  },
  loading: { type: Boolean, default: false },
  disabled: { type: Boolean, default: false },
  block: { type: Boolean, default: false },
  type: { type: String, default: 'button' }
})
defineEmits(['click'])
</script>

<style scoped>
.base-button {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: 8px;
  height: 44px;
  padding: 12px 16px;
  border-radius: var(--rb-radius-8);
  border: 1px solid transparent;
  font-family: var(--rb-font-family);
  font-size: var(--rb-font-body);
  font-weight: var(--rb-weight-medium);
  line-height: 1.2;
  cursor: pointer;
  white-space: nowrap;
  transition: background-color 0.15s ease, border-color 0.15s ease, color 0.15s ease;
}

.base-button.is-block {
  width: 100%;
}

/* Primary */
.base-button--primary {
  background: var(--rb-color-brand-primary);
  color: #fff;
}
.base-button--primary:hover:not(:disabled) {
  background: var(--rb-color-brand-hover);
}

/* Secondary */
.base-button--secondary {
  background: var(--rb-color-bg-surface);
  border-color: var(--rb-color-border-default);
  color: var(--rb-color-text-primary);
}
.base-button--secondary:hover:not(:disabled) {
  border-color: var(--rb-color-brand-primary);
}

/* Danger */
.base-button--danger {
  background: var(--rb-color-status-danger);
  color: #fff;
}
.base-button--danger:hover:not(:disabled) {
  background: #c94a4a;
}

/* Disabled 变体（视觉禁用） */
.base-button--disabled,
.base-button:disabled {
  background: var(--rb-color-brand-subtle);
  border-color: transparent;
  color: var(--rb-color-text-muted);
  cursor: not-allowed;
}

.base-button__spinner {
  width: 14px;
  height: 14px;
  border: 2px solid rgba(255, 255, 255, 0.45);
  border-top-color: #fff;
  border-radius: 50%;
  animation: base-button-spin 0.7s linear infinite;
}

@keyframes base-button-spin {
  to {
    transform: rotate(360deg);
  }
}
</style>