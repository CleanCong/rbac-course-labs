<template>
  <div class="page">
    <!-- 工具栏 -->
    <div class="toolbar">
      <div class="toolbar__search">
        <el-icon :size="16" class="toolbar__search-icon"><Search /></el-icon>
        <el-input
          v-model="keyword"
          class="toolbar__input"
          placeholder="搜索角色名称"
          clearable
          @keyup.enter="handleSearch"
          @clear="handleSearch"
        />
      </div>
      <BaseButton variant="primary" :disabled="!canCreate" @click="openCreate">新增角色</BaseButton>
    </div>

    <!-- 角色表格 -->
    <el-table v-loading="loading" :data="rows" class="role-table">
      <el-table-column label="角色名称" min-width="260">
        <template #default="{ row }">
          <div class="role-name-cell">
            <span class="role-name-cell__title">{{ row.roleName }}</span>
            <span class="role-name-cell__desc">{{ row.description }}</span>
          </div>
        </template>
      </el-table-column>

      <el-table-column label="角色标识" min-width="160">
        <template #default="{ row }">
          <span class="cell-text">{{ row.roleCode }}</span>
        </template>
      </el-table-column>

      <el-table-column label="用户数量" width="120">
        <template #default="{ row }">
          <span class="cell-strong">{{ row.userCount }}</span>
        </template>
      </el-table-column>

      <el-table-column label="权限数量" width="120">
        <template #default="{ row }">
          <span class="cell-strong">{{ row.permissionCount }}</span>
        </template>
      </el-table-column>

      <el-table-column label="创建时间" width="160">
        <template #default="{ row }">
          <span class="cell-text">{{ formatDate(row.createTime) }}</span>
        </template>
      </el-table-column>

      <el-table-column label="操作" width="220">
        <template #default="{ row }">
          <div class="row-actions">
            <button class="row-action" type="button" :disabled="!canEdit" @click="openEdit(row)">
              编辑
            </button>
            <button
              class="row-action row-action--secondary"
              type="button"
              :disabled="!canAssignPermission"
              @click="openAssignPermission(row)"
            >
              分配权限
            </button>
            <button
              class="row-action row-action--danger"
              type="button"
              :disabled="!canDelete"
              @click="openDelete(row)"
            >
              删除
            </button>
          </div>
        </template>
      </el-table-column>

      <template #empty>
        <div class="table-empty">
          <el-icon :size="24"><DocumentDelete /></el-icon>
          <p>暂无角色数据</p>
        </div>
      </template>
    </el-table>

    <!-- 分页 -->
    <div class="pagination-bar">
      <span class="pagination-bar__total">共 {{ total }} 条</span>
      <el-pagination
        :current-page="page"
        :page-size="size"
        :total="total"
        layout="prev, pager, next"
        :disabled="loading"
        @current-change="handlePageChange"
      />
      <span class="pagination-bar__size">每页 {{ size }} 条</span>
    </div>

    <!-- ==================== 新增 / 编辑 角色 ==================== -->
    <el-dialog
      v-model="formVisible"
      :title="isEdit ? '编辑角色' : '新增角色'"
      width="480px"
      :close-on-click-modal="false"
      @closed="resetForm"
    >
      <el-form ref="formRef" :model="form" :rules="formRules" label-position="top">
        <el-form-item label="角色名称" prop="roleName">
          <el-input v-model="form.roleName" placeholder="请输入角色名称" />
        </el-form-item>
        <el-form-item label="角色标识" prop="roleCode">
          <el-input
            v-model="form.roleCode"
            placeholder="请输入角色标识，如 admin"
            :disabled="isEdit"
          />
        </el-form-item>
        <el-form-item label="角色描述" prop="description">
          <el-input
            v-model="form.description"
            type="textarea"
            :rows="3"
            placeholder="请输入角色描述"
          />
        </el-form-item>
      </el-form>

      <template #footer>
        <BaseButton variant="secondary" @click="formVisible = false">取消</BaseButton>
        <BaseButton variant="primary" :loading="submitting" @click="submitForm">
          {{ isEdit ? '保存修改' : '创建角色' }}
        </BaseButton>
      </template>
    </el-dialog>

    <!-- ==================== 分配权限（重点） ==================== -->
    <el-dialog
      v-model="permissionVisible"
      title="分配权限"
      width="560px"
      top="6vh"
      :close-on-click-modal="false"
      @opened="syncCheckedKeys"
    >
      <div class="permission-role-row">
        <span class="permission-role-row__label">当前角色</span>
        <StatusBadge tone="subtle" :label="permissionTarget?.roleName || '—'" />
      </div>

      <div v-loading="treeLoading" class="permission-tree-wrapper">
        <PermissionTree
          v-if="permissionTree.length"
          ref="permissionTreeRef"
          :data="permissionTree"
          :checked-ids="currentPermissionIds"
          :default-expanded="true"
          @change="handleTreeChange"
        />
      </div>

      <template #footer>
        <BaseButton variant="secondary" @click="permissionVisible = false">取消</BaseButton>
        <BaseButton variant="primary" :loading="submitting" @click="submitPermissions">
          确认分配
        </BaseButton>
      </template>
    </el-dialog>

    <!-- ==================== 删除确认 ==================== -->
    <el-dialog v-model="deleteVisible" title="删除角色" width="480px">
      <div class="delete-body">
        <p class="delete-body__lead">确定要删除角色「{{ deleteTarget?.roleName }}」吗？</p>
        <p class="delete-body__detail">
          该角色当前关联 {{ deleteTarget?.userCount ?? 0 }} 个用户，删除前需先处理或转移这些用户的关联角色，
          否则用户将失去对应权限。此操作不可撤销。
        </p>
      </div>
      <template #footer>
        <BaseButton variant="secondary" @click="deleteVisible = false">取消</BaseButton>
        <BaseButton variant="danger" :loading="submitting" @click="submitDelete">确认删除</BaseButton>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
/**
 * RoleManagement — 对应 Figma「02 — Role Management / Desktop 1440」
 * 重点：分配权限弹窗中的树形权限选择器（三层：系统管理 → 模块 → 操作）
 * 权限：按钮禁用依据后端权限码
 */
import { ref, reactive, computed, onMounted, nextTick } from 'vue'
import { ElMessage } from 'element-plus'
import { Search, DocumentDelete } from '@element-plus/icons-vue'
import BaseButton from '@/components/common/BaseButton.vue'
import StatusBadge from '@/components/common/StatusBadge.vue'
import PermissionTree from '@/components/business/PermissionTree.vue'
import {
  getRoles,
  createRole,
  updateRole,
  deleteRole,
  assignRolePermissions
} from '@/api/role'
import { getPermissionTree } from '@/api/permission'
import { PERMISSIONS } from '@/utils/permission'
import { useAuthStore } from '@/stores/auth'

const auth = useAuthStore()

const canCreate = computed(() => auth.can(PERMISSIONS.ROLE_ADD))
const canEdit = computed(() => auth.can(PERMISSIONS.ROLE_UPDATE))
const canDelete = computed(() => auth.can(PERMISSIONS.ROLE_DELETE))
const canAssignPermission = computed(() => auth.can(PERMISSIONS.ROLE_ASSIGN_PERMISSION))

/* ---------------- 列表 ---------------- */
const loading = ref(false)
const rows = ref([])
const total = ref(0)
const page = ref(1)
const size = ref(10)
const keyword = ref('')

async function loadRoles() {
  loading.value = true
  try {
    const data = await getRoles({ page: page.value, size: size.value, keyword: keyword.value })
    rows.value = data.list || []
    total.value = data.total || 0
  } catch {
    rows.value = []
    total.value = 0
  } finally {
    loading.value = false
  }
}

function handleSearch() {
  page.value = 1
  loadRoles()
}

function handlePageChange(nextPage) {
  page.value = nextPage
  loadRoles()
}

function formatDate(value) {
  if (!value) return '—'
  return String(value).slice(0, 10)
}

/* ---------------- 新增 / 编辑 ---------------- */
const formVisible = ref(false)
const isEdit = ref(false)
const submitting = ref(false)
const formRef = ref(null)

const form = reactive({
  id: null,
  roleName: '',
  roleCode: '',
  description: ''
})

const formRules = {
  roleName: [{ required: true, message: '请输入角色名称', trigger: 'blur' }],
  roleCode: [
    { required: true, message: '请输入角色标识', trigger: 'blur' },
    { pattern: /^[a-z][a-z0-9_]*$/, message: '只能使用小写字母、数字和下划线，且以字母开头', trigger: 'blur' }
  ]
}

function resetForm() {
  form.id = null
  form.roleName = ''
  form.roleCode = ''
  form.description = ''
  formRef.value?.clearValidate()
}

function openCreate() {
  isEdit.value = false
  resetForm()
  formVisible.value = true
}

function openEdit(row) {
  isEdit.value = true
  Object.assign(form, {
    id: row.id,
    roleName: row.roleName,
    roleCode: row.roleCode,
    description: row.description
  })
  formVisible.value = true
}

async function submitForm() {
  if (!formRef.value) return
  try {
    await formRef.value.validate()
  } catch {
    return
  }

  submitting.value = true
  try {
    if (isEdit.value) {
      await updateRole({
        id: form.id,
        roleName: form.roleName,
        roleCode: form.roleCode,
        description: form.description
      })
      ElMessage.success('角色更新成功')
    } else {
      await createRole({
        roleName: form.roleName,
        roleCode: form.roleCode,
        description: form.description
      })
      ElMessage.success('角色创建成功')
    }
    formVisible.value = false
    await loadRoles()
  } catch {
    // 统一错误处理
  } finally {
    submitting.value = false
  }
}

/* ---------------- 分配权限（权限树） ---------------- */
const permissionVisible = ref(false)
const permissionTarget = ref(null)
const permissionTree = ref([])
const permissionTreeRef = ref(null)
const treeLoading = ref(false)
const checkedPermissionIds = ref([])
const currentPermissionIds = ref([])

const defaultExpandedKeys = computed(() => permissionTree.value.map((n) => n.id))

async function loadPermissionTree() {
  if (permissionTree.value.length) return
  treeLoading.value = true
  try {
    const data = await getPermissionTree()
    permissionTree.value = data || []
  } catch {
    permissionTree.value = []
  } finally {
    treeLoading.value = false
  }
}

/** 从权限树中收集全部叶子节点 id（用于回显时只设置叶子，父节点由树自动推导半选/全选） */
function collectLeafIds(nodes, acc = []) {
  for (const node of nodes || []) {
    const children = node.children || []
    if (children.length === 0) acc.push(node.id)
    else collectLeafIds(children, acc)
  }
  return acc
}

async function openAssignPermission(row) {
  permissionTarget.value = row
  await loadPermissionTree()

  // 关键：el-tree 在 check-strictly=false 时会根据子节点自动推导父节点状态。
  // 若把父节点 id 也传给 setCheckedKeys，父节点会被强制全选，导致没有半选态。
  // 因此这里只回显「叶子节点」中实际被授予的部分。
  const leafIds = collectLeafIds(permissionTree.value)
  const granted = new Set(row.permissionIds || [])
  const leafChecked = leafIds.filter((id) => granted.has(id))

  currentPermissionIds.value = leafChecked
  checkedPermissionIds.value = [...(row.permissionIds || [])]
  permissionVisible.value = true
}

function syncCheckedKeys() {
  nextTick(() => {
    permissionTreeRef.value?.setCheckedKeys(currentPermissionIds.value)
  })
}

function handleTreeChange(payload) {
  // 保存含半选父节点在内的全部 key：提交给后端时由后端组合模式再做继承计算
  checkedPermissionIds.value = payload.checkedKeys
}

async function submitPermissions() {
  submitting.value = true
  try {
    // 提交被勾选的节点 id（含父节点），后端会按组合模式展开整棵子树
    const keys = permissionTreeRef.value?.getCheckedKeys() || []
    await assignRolePermissions(permissionTarget.value.id, keys)
    ElMessage.success('权限分配成功')
    permissionVisible.value = false
    await loadRoles()
  } catch {
    // 统一错误处理
  } finally {
    submitting.value = false
  }
}

/* ---------------- 删除 ---------------- */
const deleteVisible = ref(false)
const deleteTarget = ref(null)

function openDelete(row) {
  deleteTarget.value = row
  deleteVisible.value = true
}

async function submitDelete() {
  submitting.value = true
  try {
    await deleteRole(deleteTarget.value.id)
    ElMessage.success('角色已删除')
    deleteVisible.value = false
    if (rows.value.length === 1 && page.value > 1) page.value -= 1
    await loadRoles()
  } catch {
    // 统一错误处理
  } finally {
    submitting.value = false
  }
}

onMounted(loadRoles)
</script>

<style scoped>
.page {
  display: flex;
  flex-direction: column;
  gap: var(--rb-spacing-16);
  min-width: 0;
}

.toolbar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--rb-spacing-16);
  height: 56px;
}

.toolbar__search {
  display: flex;
  align-items: center;
  gap: var(--rb-spacing-8);
}

.toolbar__search-icon {
  color: var(--rb-color-text-muted);
}

.toolbar__input {
  width: 320px;
}

.role-name-cell {
  display: flex;
  flex-direction: column;
  gap: var(--rb-spacing-4);
}

.role-name-cell__title {
  font-size: var(--rb-font-component);
  font-weight: var(--rb-weight-medium);
  color: var(--rb-color-text-primary);
}

.role-name-cell__desc {
  font-size: var(--rb-font-caption);
  color: var(--rb-color-text-secondary);
}

.cell-text {
  font-size: var(--rb-font-component);
  color: var(--rb-color-text-secondary);
}

.cell-strong {
  font-size: var(--rb-font-component);
  font-weight: var(--rb-weight-medium);
  color: var(--rb-color-text-primary);
}

.row-actions {
  display: flex;
  align-items: center;
  gap: var(--rb-spacing-16);
}

.row-action {
  border: none;
  background: transparent;
  padding: 0;
  font-family: var(--rb-font-family);
  font-size: var(--rb-font-caption);
  font-weight: var(--rb-weight-medium);
  color: var(--rb-color-brand-primary);
  cursor: pointer;
}

.row-action--secondary {
  color: var(--rb-color-text-secondary);
}

.row-action--danger {
  color: var(--rb-color-status-danger);
}

.row-action:disabled {
  color: var(--rb-color-text-muted);
  cursor: not-allowed;
  opacity: 0.55;
}

.row-action:not(:disabled):hover {
  text-decoration: underline;
}

.pagination-bar {
  display: flex;
  align-items: center;
  gap: var(--rb-spacing-16);
}

.pagination-bar__total {
  margin-right: auto;
  font-size: var(--rb-font-caption);
  color: var(--rb-color-text-secondary);
}

.pagination-bar__size {
  font-size: var(--rb-font-caption);
  color: var(--rb-color-text-secondary);
}

.table-empty {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: var(--rb-spacing-8);
  padding: var(--rb-spacing-32) 0;
  color: var(--rb-color-text-muted);
}

/* 分配权限弹窗 */
.permission-role-row {
  display: flex;
  align-items: center;
  gap: var(--rb-spacing-8);
  padding-bottom: var(--rb-spacing-16);
  border-bottom: 1px solid var(--rb-color-border-default);
  margin-bottom: var(--rb-spacing-12);
}

.permission-role-row__label {
  font-size: var(--rb-font-component);
  color: var(--rb-color-text-secondary);
}

.permission-tree-wrapper {
  min-height: 320px;
}

.delete-body {
  display: flex;
  flex-direction: column;
  gap: var(--rb-spacing-8);
}

.delete-body__lead {
  font-size: var(--rb-font-body);
  font-weight: var(--rb-weight-medium);
  color: var(--rb-color-text-primary);
}

.delete-body__detail {
  font-size: var(--rb-font-component);
  color: var(--rb-color-text-secondary);
  line-height: 1.6;
}
</style>