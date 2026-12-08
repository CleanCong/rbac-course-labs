<template>
  <div class="user-menu" ref="rootRef">
    <button class="user-menu__trigger" type="button" @click="toggle">
      <UserAvatar :name="auth.displayName" size="lg" />
      <span class="user-menu__info">
        <span class="user-menu__name">{{ auth.displayName || '未登录' }}</span>
        <span class="user-menu__role">{{ auth.roleLabel }}</span>
      </span>
      <el-icon class="user-menu__chevron" :class="{ 'is-open': open }" :size="14">
        <ArrowDown />
      </el-icon>
    </button>

    <transition name="user-menu-fade">
      <div v-if="open" class="user-menu__popup">
        <button class="user-menu__item" type="button" @click="handleProfile">
          <el-icon :size="16"><User /></el-icon>
          <span>个人资料</span>
        </button>
        <button class="user-menu__item user-menu__item--danger" type="button" @click="handleLogout">
          <el-icon :size="16"><SwitchButton /></el-icon>
          <span>退出登录</span>
        </button>
      </div>
    </transition>
  </div>
</template>

<script setup>
/**
 * UserMenu — 对应 Figma「User Menu / Closed」与「User Menu / Open」
 * 规格：触发器 36 高，头像 36 圆形，姓名 13 Medium，角色 11 muted
 * 弹窗：宽 200，白底，1px 边框，圆角 12，内边距 8，条目内边距 10
 */
import { ref, onMounted, onBeforeUnmount } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessageBox } from 'element-plus'
import { ArrowDown, User, SwitchButton } from '@element-plus/icons-vue'
import { useAuthStore } from '@/stores/auth'
import UserAvatar from '@/components/common/UserAvatar.vue'

const auth = useAuthStore()
const router = useRouter()
const open = ref(false)
const rootRef = ref(null)

function toggle() {
  open.value = !open.value
}

function close() {
  open.value = false
}

function handleProfile() {
  close()
  // 个人资料为预留入口（实验未要求该页面）
  void 0
}

async function handleLogout() {
  close()
  try {
    await ElMessageBox.confirm('确定要退出登录吗？', '退出登录', {
      confirmButtonText: '退出',
      cancelButtonText: '取消',
      type: 'warning'
    })
  } catch {
    return
  }
  await auth.logout()
  router.replace('/login')
}

function onClickOutside(event) {
  if (rootRef.value && !rootRef.value.contains(event.target)) close()
}

onMounted(() => document.addEventListener('mousedown', onClickOutside))
onBeforeUnmount(() => document.removeEventListener('mousedown', onClickOutside))
</script>

<style scoped>
.user-menu {
  position: relative;
}

.user-menu__trigger {
  display: flex;
  align-items: center;
  gap: var(--rb-spacing-8);
  height: 36px;
  padding: 0;
  border: none;
  background: transparent;
  cursor: pointer;
  font-family: var(--rb-font-family);
}

.user-menu__info {
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  gap: 2px;
  line-height: 1.2;
}

.user-menu__name {
  font-size: var(--rb-font-component);
  font-weight: var(--rb-weight-medium);
  color: var(--rb-color-text-primary);
  white-space: nowrap;
}

.user-menu__role {
  font-size: 11px;
  color: var(--rb-color-text-muted);
  white-space: nowrap;
}

.user-menu__chevron {
  color: var(--rb-color-text-muted);
  transition: transform 0.18s ease;
}

.user-menu__chevron.is-open {
  transform: rotate(180deg);
}

.user-menu__popup {
  position: absolute;
  top: calc(100% + 8px);
  right: 0;
  width: 200px;
  padding: var(--rb-spacing-8);
  background: var(--rb-color-bg-surface);
  border: 1px solid var(--rb-color-border-default);
  border-radius: var(--rb-radius-12);
  box-shadow: 0 8px 24px rgba(23, 27, 36, 0.08);
  display: flex;
  flex-direction: column;
  gap: var(--rb-spacing-4);
  z-index: 30;
}

.user-menu__item {
  display: flex;
  align-items: center;
  gap: var(--rb-spacing-12);
  width: 100%;
  padding: 10px;
  border: none;
  border-radius: var(--rb-radius-8);
  background: transparent;
  color: var(--rb-color-text-primary);
  font-family: var(--rb-font-family);
  font-size: var(--rb-font-body);
  text-align: left;
  cursor: pointer;
  transition: background-color 0.15s ease;
}

.user-menu__item:hover {
  background: var(--rb-color-bg-canvas);
}

.user-menu__item--danger {
  color: var(--rb-color-status-danger);
}

.user-menu-fade-enter-active,
.user-menu-fade-leave-active {
  transition: opacity 0.15s ease, transform 0.15s ease;
}

.user-menu-fade-enter-from,
.user-menu-fade-leave-to {
  opacity: 0;
  transform: translateY(-4px);
}
</style>