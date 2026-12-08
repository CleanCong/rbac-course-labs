<template>
  <div class="login-page">
    <!-- ==================== 左侧品牌区 560×900 ==================== -->
    <section class="brand-section">
      <div class="brand-motif brand-motif--top" />
      <div class="brand-motif brand-motif--bottom" />

      <div class="brand-content">
        <div class="brand-logo">
          <el-icon :size="26"><Lock /></el-icon>
        </div>
        <h1 class="brand-name">RBAC Access Console</h1>
        <p class="brand-tagline">统一身份与权限管理平台</p>
        <p class="brand-desc">
          面向企业的一体化身份接入、角色管理与访问审计平台，以清晰的层级与克制的视觉，让每一次权限分配都有据可依。
        </p>
      </div>
    </section>

    <!-- ==================== 右侧登录区 880×900 ==================== -->
    <section class="login-section">
      <div class="login-form-area">
        <div class="login-inner">
          <header class="login-header">
            <h2 class="login-title">欢迎回来</h2>
            <p class="login-subtitle">登录以管理用户、角色与访问策略</p>
          </header>

          <form class="login-form" @submit.prevent="handleSubmit">
            <!-- 用户名 -->
            <div class="field">
              <label class="field__label" for="username">用户名</label>
              <el-input
                id="username"
                v-model="form.username"
                class="field__input"
                placeholder="请输入用户名"
                autocomplete="username"
                :class="{ 'is-error': errorMessage }"
                @keyup.enter="handleSubmit"
              />
            </div>

            <!-- 密码 -->
            <div class="field">
              <label class="field__label" for="password">密码</label>
              <el-input
                id="password"
                v-model="form.password"
                class="field__input"
                type="password"
                placeholder="请输入密码"
                show-password
                autocomplete="current-password"
                :class="{ 'is-error': errorMessage }"
                @keyup.enter="handleSubmit"
              />
            </div>

            <!-- 错误提示（保留高度占位，避免布局跳动） -->
            <p class="error-message" :class="{ 'is-visible': errorMessage }">
              {{ errorMessage }}
            </p>

            <!-- 记住登录状态 -->
            <div class="remember-row">
              <el-checkbox v-model="form.remember">记住登录状态</el-checkbox>
            </div>

            <!-- 登录按钮 -->
            <BaseButton
              variant="primary"
              block
              :loading="loading"
              class="login-submit"
              @click="handleSubmit"
            >
              {{ loading ? '登录中…' : '登录' }}
            </BaseButton>
          </form>
        </div>
      </div>

      <!-- 页脚：安全提示 + 版权（贴合底部，对齐设计稿 y≈821） -->
      <footer class="login-footer">
        <span>请通过受控网络访问，妥善保管账号凭据</span>
        <span>© 2026 RBAC Access Console · v1.0.0</span>
      </footer>
    </section>
  </div>
</template>

<script setup>
/**
 * Login — 对应 Figma「01 — Login / Login / Desktop 1440」
 * 布局：左 560 品牌区（subtle 底 + 几何装饰）+ 右 880 表单区（白底）
 * 状态：Default / Error / Loading（Figma 三种状态均在此实现）
 */
import { reactive, ref } from 'vue'
import { useRouter, useRoute } from 'vue-router'
import { ElMessage } from 'element-plus'
import { Lock } from '@element-plus/icons-vue'
import BaseButton from '@/components/common/BaseButton.vue'
import { useAuthStore } from '@/stores/auth'
import { firstAccessiblePath } from '@/utils/permission'
import { isMock } from '@/api/mode'

const router = useRouter()
const route = useRoute()
const auth = useAuthStore()

const form = reactive({
  username: 'admin',
  password: isMock() ? 'admin123' : 'password',
  remember: false
})

const loading = ref(false)
const errorMessage = ref('')

async function handleSubmit() {
  if (loading.value) return
  errorMessage.value = ''

  if (!form.username.trim()) {
    errorMessage.value = '请输入用户名'
    return
  }
  if (!form.password) {
    errorMessage.value = '请输入密码'
    return
  }

  loading.value = true
  try {
    await auth.login({
      username: form.username.trim(),
      password: form.password
    })
    ElMessage.success('登录成功')
    const redirect = route.query.redirect
    router.replace(
      typeof redirect === 'string' && redirect
        ? redirect
        : firstAccessiblePath(auth.permissions)
    )
  } catch (err) {
    // 错误态：表单内提示（对齐设计稿）+ Toast（手册要求）
    errorMessage.value = err?.message || '用户名或密码错误，请重新输入'
    ElMessage.error(errorMessage.value)
  } finally {
    loading.value = false
  }
}
</script>

<style scoped>
.login-page {
  display: flex;
  width: 100%;
  height: 100vh;
  overflow: hidden;
  background: var(--rb-color-bg-canvas);
}

/* ---------------- 品牌区 ---------------- */
.brand-section {
  position: relative;
  width: 560px;
  flex-shrink: 0;
  height: 100%;
  background: var(--rb-color-brand-subtle);
  padding: 64px;
  display: flex;
  flex-direction: column;
  justify-content: center;
  overflow: hidden;
}

/* 轻量几何装饰（对应设计稿 BrandMotifA/B，6% 与 5% 透明度） */
.brand-motif {
  position: absolute;
  border-radius: 50%;
  background: var(--rb-color-brand-primary);
  pointer-events: none;
}

.brand-motif--top {
  width: 240px;
  height: 240px;
  opacity: 0.06;
  top: -90px;
  right: -56px;
}

.brand-motif--bottom {
  width: 160px;
  height: 160px;
  opacity: 0.05;
  bottom: 100px;
  left: -60px;
}

.brand-content {
  position: relative;
  z-index: 1;
  display: flex;
  flex-direction: column;
  gap: var(--rb-spacing-24);
}

.brand-logo {
  width: 56px;
  height: 56px;
  border-radius: var(--rb-radius-12);
  background: var(--rb-color-brand-primary);
  color: #fff;
  display: flex;
  align-items: center;
  justify-content: center;
}

.brand-name {
  font-size: var(--rb-font-page-title);
  font-weight: var(--rb-weight-semibold);
  color: var(--rb-color-text-primary);
  line-height: 1.3;
}

.brand-tagline {
  font-size: var(--rb-font-body);
  color: var(--rb-color-text-secondary);
}

.brand-desc {
  font-size: var(--rb-font-body);
  color: var(--rb-color-text-secondary);
  line-height: 1.6;
  max-width: 432px;
}

/* ---------------- 登录区 ---------------- */
.login-section {
  flex: 1;
  min-width: 0;
  height: 100%;
  background: var(--rb-color-bg-surface);
  padding: 88px 96px 64px;
  display: flex;
  flex-direction: column;
  overflow-y: auto;
}

/* 表单区撑满剩余高度，页脚因此贴到底部（对齐设计稿 y≈821） */
.login-form-area {
  flex: 1;
  display: flex;
  flex-direction: column;
}

.login-inner {
  width: 100%;
  max-width: 400px;
  display: flex;
  flex-direction: column;
  gap: var(--rb-spacing-24);
}

.login-header {
  display: flex;
  flex-direction: column;
  gap: var(--rb-spacing-8);
}

.login-title {
  font-size: var(--rb-font-display);
  font-weight: var(--rb-weight-semibold);
  color: var(--rb-color-text-primary);
  line-height: 1.2;
}

.login-subtitle {
  font-size: var(--rb-font-body);
  color: var(--rb-color-text-secondary);
}

.login-form {
  display: flex;
  flex-direction: column;
  gap: var(--rb-spacing-16);
}

.field {
  display: flex;
  flex-direction: column;
  gap: var(--rb-spacing-8);
}

.field__label {
  font-size: var(--rb-font-component);
  font-weight: var(--rb-weight-medium);
  color: var(--rb-color-text-primary);
}

.field__input {
  width: 100%;
}

/* 错误态输入框描边（对齐 Figma Input / State=Error） */
.field__input.is-error :deep(.el-input__wrapper) {
  box-shadow: 0 0 0 1px var(--rb-color-status-danger) inset;
}

.error-message {
  min-height: 16px;
  font-size: var(--rb-font-component);
  color: var(--rb-color-status-danger);
  opacity: 0;
  transition: opacity 0.15s ease;
  margin-top: calc(-1 * var(--rb-spacing-8));
}

.error-message.is-visible {
  opacity: 1;
}

.remember-row {
  display: flex;
  align-items: center;
  height: 20px;
}

.login-submit {
  margin-top: var(--rb-spacing-8);
}

.login-footer {
  width: 100%;
  max-width: 400px;
  display: flex;
  flex-direction: column;
  gap: var(--rb-spacing-4);
  font-size: var(--rb-font-caption);
  color: var(--rb-color-text-secondary);
  padding-top: var(--rb-spacing-24);
}
</style>