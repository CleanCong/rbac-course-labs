<template>
  <section class="perm-page">
    <div class="perm-summary">
      <div class="perm-summary__stat">
        <span class="perm-summary__value">{{ nodeCount }}</span>
        <span class="perm-summary__label">权限节点</span>
      </div>
      <div class="perm-summary__stat">
        <span class="perm-summary__value">{{ groupCount }}</span>
        <span class="perm-summary__label">分组节点</span>
      </div>
      <div class="perm-summary__stat">
        <span class="perm-summary__value">{{ leafCount }}</span>
        <span class="perm-summary__label">叶子权限</span>
      </div>
      <p class="perm-summary__hint">
        数据来自后端组合模式（实验二）返回的树结构，前端只负责渲染，不计算继承关系。
      </p>
    </div>

    <div v-loading="loading" class="perm-panel">
      <div class="perm-panel__head">
        <div>
          <h2 class="perm-panel__title">权限树</h2>
          <p class="perm-panel__desc">system → 资源分组 → 操作权限，三层结构</p>
        </div>
        <BaseButton variant="secondary" :loading="loading" @click="load">刷新</BaseButton>
      </div>

      <el-tree
        v-if="tree.length"
        :data="tree"
        :props="{ label: 'permName', children: 'children' }"
        node-key="id"
        default-expand-all
        class="perm-tree"
      >
        <template #default="{ data }">
          <span class="perm-node">
            <span class="perm-node__name">{{ data.permName }}</span>
            <span class="perm-node__code">{{ data.permCode }}</span>
            <span class="perm-node__kind">
              {{ data.children && data.children.length ? '分组' : '操作' }}
            </span>
          </span>
        </template>
      </el-tree>
      <el-empty v-else-if="!loading" description="暂无权限数据" />
    </div>
  </section>
</template>

<script setup>
/**
 * PermissionTree — 权限树页
 * -------------------------------------------------------------------------
 * 对应实验六手册 3.5：直接使用 el-tree 渲染后端返回的树结构，
 * props 映射 permName 为显示字段、children 为子节点。
 * 本页只读，不提供勾选与编辑；分配权限仍在角色管理弹窗中完成。
 */
import { computed, onMounted, ref } from 'vue'
import { ElMessage } from 'element-plus'
import BaseButton from '@/components/common/BaseButton.vue'
import { getPermissionTree } from '@/api/permission'

const loading = ref(false)
const tree = ref([])

function countNodes(nodes) {
  let total = 0
  let groups = 0
  let leaves = 0
  for (const node of nodes || []) {
    total += 1
    const children = node.children || []
    if (children.length) {
      groups += 1
      const sub = countNodes(children)
      total += sub.total
      groups += sub.groups
      leaves += sub.leaves
    } else {
      leaves += 1
    }
  }
  return { total, groups, leaves }
}

const stats = computed(() => countNodes(tree.value))
const nodeCount = computed(() => stats.value.total)
const groupCount = computed(() => stats.value.groups)
const leafCount = computed(() => stats.value.leaves)

async function load() {
  loading.value = true
  try {
    tree.value = await getPermissionTree()
  } catch (err) {
    ElMessage.error(err?.message || '权限树加载失败')
  } finally {
    loading.value = false
  }
}

onMounted(load)
</script>

<style scoped>
.perm-page {
  display: flex;
  flex-direction: column;
  gap: var(--rb-spacing-24);
  min-width: 0;
}

.perm-summary {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 180px)) 1fr;
  gap: var(--rb-spacing-16);
  align-items: center;
  padding: var(--rb-spacing-16) var(--rb-spacing-24);
  background: var(--rb-color-bg-surface);
  border: 1px solid var(--rb-color-border-default);
  border-radius: var(--rb-radius-12);
}

.perm-summary__stat {
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.perm-summary__value {
  font-size: 28px;
  font-weight: var(--rb-weight-semibold);
  color: var(--rb-color-text-primary);
  line-height: 1.2;
}

.perm-summary__label {
  font-size: var(--rb-font-caption);
  color: var(--rb-color-text-secondary);
}

.perm-summary__hint {
  font-size: var(--rb-font-caption);
  color: var(--rb-color-text-muted);
  line-height: 1.6;
  text-align: right;
}

.perm-panel {
  min-height: 320px;
  padding: var(--rb-spacing-24);
  background: var(--rb-color-bg-surface);
  border: 1px solid var(--rb-color-border-default);
  border-radius: var(--rb-radius-12);
}

.perm-panel__head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: var(--rb-spacing-16);
  margin-bottom: var(--rb-spacing-16);
}

.perm-panel__title {
  font-size: var(--rb-font-section);
  font-weight: var(--rb-weight-semibold);
  color: var(--rb-color-text-primary);
}

.perm-panel__desc {
  margin-top: 4px;
  font-size: var(--rb-font-caption);
  color: var(--rb-color-text-secondary);
}

.perm-tree {
  padding: 4px 0 8px;
}

.perm-tree :deep(.el-tree-node__content) {
  height: 40px;
  border-radius: var(--rb-radius-8);
}

.perm-tree :deep(.el-tree-node__content:hover) {
  background: var(--rb-color-bg-canvas);
}

.perm-node {
  display: inline-flex;
  align-items: center;
  gap: var(--rb-spacing-8);
}

.perm-node__name {
  font-size: var(--rb-font-body);
  color: var(--rb-color-text-primary);
}

.perm-node__code {
  font-size: 11px;
  color: var(--rb-color-text-muted);
  font-family: var(--rb-font-mono, monospace);
}

.perm-node__kind {
  padding: 0 6px;
  font-size: 11px;
  color: var(--rb-color-text-secondary);
  border: 1px solid var(--rb-color-border-default);
  border-radius: 999px;
}
</style>
