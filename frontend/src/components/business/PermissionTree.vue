<template>
  <el-tree
    ref="treeRef"
    class="permission-tree"
    :data="treeData"
    :props="treeProps"
    node-key="id"
    show-checkbox
    :default-expand-all="defaultExpanded"
    :default-checked-keys="checkedKeys"
    :check-strictly="false"
    @check="handleCheck"
  >
    <template #default="{ data }">
      <span class="permission-tree__node">
        <span class="permission-tree__name">{{ data.permName }}</span>
        <span class="permission-tree__code">{{ data.permCode }}</span>
      </span>
    </template>
  </el-tree>
</template>

<script setup>
/**
 * PermissionTree — 对应 Figma「Assign Permissions Dialog」中的「Permission Tree」
 * -------------------------------------------------------------------------
 * 结构：系统管理 → 用户管理/角色管理/审计日志 → 叶子权限（三层）
 * 状态：未勾选 / 已勾选 / 半选（Indeterminate，el-tree 自动推导）/ 展开 / 折叠
 *
 * 说明：勾选的父子联动仅用于界面表现与回显；
 * 真正的权限继承（向下展开整棵子树、拒绝优先、向上补路径）由后端实验二组合模式计算。
 */
import { ref, watch, nextTick } from 'vue'

const props = defineProps({
  /** 权限树（后端组合模式返回的树形结构） */
  data: { type: Array, default: () => [] },
  /** 已选中的权限 id 列表（仅叶子，用于回显；父节点状态由树自动推导） */
  checkedIds: { type: Array, default: () => [] },
  /** 是否默认展开全部节点 */
  defaultExpanded: { type: Boolean, default: true }
})

const emit = defineEmits(['change'])

const treeRef = ref(null)

const treeProps = {
  children: 'children',
  label: 'permName'
}

const treeData = ref(props.data)
const checkedKeys = ref(props.checkedIds)

watch(
  () => props.data,
  (val) => {
    treeData.value = val
  }
)

watch(
  () => props.checkedIds,
  async (val) => {
    await nextTick()
    if (treeRef.value) treeRef.value.setCheckedKeys(val || [], false)
  }
)

/** 勾选变化：向上抛出选中节点与被半选的父节点 */
function handleCheck() {
  if (!treeRef.value) return
  const checked = treeRef.value.getCheckedKeys()
  const halfChecked = treeRef.value.getHalfCheckedKeys()
  emit('change', {
    checkedKeys: checked,
    halfCheckedKeys: halfChecked,
    allCheckedKeys: [...checked, ...halfChecked]
  })
}

defineExpose({
  getCheckedKeys: () => treeRef.value?.getCheckedKeys() || [],
  getHalfCheckedKeys: () => treeRef.value?.getHalfCheckedKeys() || [],
  setCheckedKeys: (keys) => treeRef.value?.setCheckedKeys(keys || [], false)
})
</script>

<style scoped>
.permission-tree {
  max-height: 380px;
  overflow-y: auto;
  overflow-x: hidden;
  padding: 8px 4px 16px;
}

.permission-tree__node {
  display: inline-flex;
  align-items: center;
  gap: var(--rb-spacing-8);
}

.permission-tree__name {
  font-size: var(--rb-font-component);
  color: var(--rb-color-text-primary);
}

.permission-tree__code {
  font-size: 11px;
  color: var(--rb-color-text-muted);
}
</style>
