<template>
  <div class="page">
    <!-- 工具栏 -->
    <div class="toolbar">
      <div class="toolbar__search">
        <el-icon :size="16" class="toolbar__search-icon"><Search /></el-icon>
        <el-input
          v-model="keyword"
          class="toolbar__input"
          placeholder="搜索用户名或邮箱"
          clearable
          @keyup.enter="handleSearch"
          @clear="handleSearch"
        />
      </div>
      <BaseButton
        variant="primary"
        :disabled="!canCreate"
        :title="canCreate ? '' : '无新增用户权限'"
        @click="openCreate"
      >
        新增用户
      </BaseButton>
    </div>

    <!-- 用户表格 -->
    <el-table v-loading="loading" :data="rows" class="user-table">
      <el-table-column label="用户" min-width="200">
        <template #default="{ row }">
          <div class="user-cell">
            <UserAvatar :name="row.username" size="md" />
            <span class="user-cell__name">{{ row.username }}</span>
          </div>
        </template>
      </el-table-column>

      <el-table-column label="邮箱" min-width="240">
        <template #default="{ row }">
          <span class="cell-text">{{ row.email }}</span>
        </template>
      </el-table-column>

      <el-table-column label="角色" min-width="150">
        <template #default="{ row }">
          <div class="role-tags">
            <StatusBadge
              v-for="name in row.roleNames"
              :key="name"
              tone="subtle"
              :label="name"
            />
            <span v-if="!row.roleNames || !row.roleNames.length" class="cell-muted">—</span>
          </div>
        </template>
      </el-table-column>

      <el-table-column label="状态" width="120">
        <template #default="{ row }">
          <StatusBadge
            :tone="row.status === 'ENABLED' ? 'success' : 'danger'"
            :label="row.status === 'ENABLED' ? '启用' : '禁用'"
          />
        </template>
      </el-table-column>

      <el-table-column label="操作" width="220" align="left">
        <template #default="{ row }">
          <div class="row-actions">
            <button
              class="row-action"
              type="button"
              :disabled="!canEdit"
              @click="openEdit(row)"
            >
              编辑
            </button>
            <button
              class="row-action row-action--secondary"
              type="button"
              :disabled="!canAssignRole"
              @click="openAssignRole(row)"
            >
              分配角色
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
          <p>暂无用户数据</p>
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

    <!-- ==================== 新增 / 编辑 用户弹窗 ==================== -->
    <el-dialog
      v-model="formVisible"
      :title="isEdit ? '编辑用户' : '新增用户'"
      width="480px"
      :close-on-click-modal="false"
      @closed="resetForm"
    >
      <el-form ref="formRef" :model="form" :rules="formRules" label-position="top">
        <el-form-item label="用户名" prop="username">
          <el-input v-model="form.username" placeholder="请输入用户名" />
        </el-form-item>

        <el-form-item label="邮箱" prop="email">
          <el-input v-model="form.email" placeholder="请输入邮箱" />
        </el-form-item>

        <template v-if="!isEdit">
          <el-form-item label="密码" prop="password">
            <el-input v-model="form.password" type="password" placeholder="请输入密码" show-password />
          </el-form-item>
          <el-form-item label="确认密码" prop="confirmPassword">
            <el-input v-model="form.confirmPassword" type="password" placeholder="请再次输入密码" show-password />
          </el-form-item>
        </template>

        <el-form-item label="角色" prop="roleIds">
          <el-select v-model="form.roleIds" multiple placeholder="请选择角色" style="width: 100%">
            <el-option
              v-for="role in roleOptions"
              :key="role.id"
              :label="role.roleName"
              :value="role.id"
            />
          </el-select>
        </el-form-item>

        <el-form-item label="状态" prop="status">
          <el-select v-model="form.status" placeholder="请选择状态" style="width: 100%">
            <el-option label="启用" value="ENABLED" />
            <el-option label="禁用" value="DISABLED" />
          </el-select>
        </el-form-item>
      </el-form>

      <template #footer>
        <BaseButton variant="secondary" @click="formVisible = false">取消</BaseButton>
        <BaseButton variant="primary" :loading="submitting" @click="submitForm">
          {{ isEdit ? '保存修改' : '创建用户' }}
        </BaseButton>
      </template>
    </el-dialog>

    <!-- ==================== 分配角色弹窗 ==================== -->
    <el-dialog v-model="assignVisible" title="分配角色" width="480px" :close-on-click-modal="false">
      <p class="dialog-desc">为该用户分配角色权限，支持多选。</p>
      <div class="assign-user-info">
        <UserAvatar :name="assignTarget?.username || ''" size="sm" />
        <span>{{ assignTarget?.username }}</span>
        <span class="assign-user-info__email">{{ assignTarget?.email }}</span>
      </div>

      <el-checkbox-group v-model="assignRoleIds" class="assign-role-list">
        <el-checkbox v-for="role in roleOptions" :key="role.id" :label="role.id">
          {{ role.roleName }}
        </el-checkbox>
      </el-checkbox-group>

      <template #footer>
        <BaseButton variant="secondary" @click="assignVisible = false">取消</BaseButton>
        <BaseButton variant="primary" :loading="submitting" @click="submitAssignRoles">
          确认分配
        </BaseButton>
      </template>
    </el-dialog>

    <!-- ==================== 删除确认弹窗 ==================== -->
    <el-dialog v-model="deleteVisible" title="删除用户" width="480px">
      <div class="delete-body">
        <p class="delete-body__lead">确定要删除用户「{{ deleteTarget?.username }}」吗？</p>
        <p class="delete-body__detail">
          删除后该用户的访问权限将立即失效，相关操作记录将被保留，此操作不可撤销。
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
 * UserManagement — 对应 Figma「01 — User Management / Desktop 1440」
 * 功能：列表 / 搜索 / 分页 / 新增 / 编辑 / 删除 / 分配角色 / 无权限置灰
 * 权限：按钮是否禁用完全依据后端下发的权限码（auth.can）
 */
import { ref, reactive, computed, onMounted } from 'vue'
import { ElMessage } from 'element-plus'
import { Search, DocumentDelete } from '@element-plus/icons-vue'
import BaseButton from '@/components/common/BaseButton.vue'
import StatusBadge from '@/components/common/StatusBadge.vue'
import UserAvatar from '@/components/common/UserAvatar.vue'
import { getUsers, createUser, updateUser, deleteUser, assignUserRoles } from '@/api/user'
import { getRoles } from '@/api/role'
import { PERMISSIONS } from '@/utils/permission'
import { useAuthStore } from '@/stores/auth'

const auth = useAuthStore()

/* ---------------- 权限判断（仅控制 UI） ---------------- */
const canCreate = computed(() => auth.can(PERMISSIONS.USER_ADD))
const canEdit = computed(() => auth.can(PERMISSIONS.USER_UPDATE))
const canDelete = computed(() => auth.can(PERMISSIONS.USER_DELETE))
const canAssignRole = computed(() => auth.can(PERMISSIONS.USER_ASSIGN_ROLE))

/* ---------------- 列表状态 ---------------- */
const loading = ref(false)
const rows = ref([])
const total = ref(0)
const page = ref(1)
const size = ref(10)
const keyword = ref('')
const roleOptions = ref([])

async function loadUsers() {
  loading.value = true
  try {
    const data = await getUsers({
      page: page.value,
      size: size.value,
      keyword: keyword.value
    })
    rows.value = data.list || []
    total.value = data.total || 0
  } catch {
    rows.value = []
    total.value = 0
  } finally {
    loading.value = false
  }
}

async function loadRoles() {
  try {
    const data = await getRoles({ page: 1, size: 100 })
    roleOptions.value = data.list || []
  } catch {
    roleOptions.value = []
  }
}

function handleSearch() {
  page.value = 1
  loadUsers()
}

function handlePageChange(nextPage) {
  page.value = nextPage
  loadUsers()
}

/* ---------------- 新增 / 编辑 ---------------- */
const formVisible = ref(false)
const isEdit = ref(false)
const submitting = ref(false)
const formRef = ref(null)

const form = reactive({
  id: null,
  username: '',
  email: '',
  password: '',
  confirmPassword: '',
  roleIds: [],
  status: 'ENABLED'
})

const validateConfirm = (rule, value, callback) => {
  if (isEdit.value) return callback()
  if (!value) return callback(new Error('请再次输入密码'))
  if (value !== form.password) return callback(new Error('两次输入的密码不一致'))
  callback()
}

const formRules = {
  username: [{ required: true, message: '请输入用户名', trigger: 'blur' }],
  email: [
    { required: true, message: '请输入邮箱', trigger: 'blur' },
    { type: 'email', message: '请输入正确的邮箱地址', trigger: 'blur' }
  ],
  password: [{ required: true, message: '请输入密码', trigger: 'blur' }],
  confirmPassword: [{ validator: validateConfirm, trigger: 'blur' }]
}

function resetForm() {
  form.id = null
  form.username = ''
  form.email = ''
  form.password = ''
  form.confirmPassword = ''
  form.roleIds = []
  form.status = 'ENABLED'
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
    username: row.username,
    email: row.email,
    password: '',
    confirmPassword: '',
    roleIds: [...(row.roleIds || [])],
    status: row.status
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
      await updateUser({
        id: form.id,
        username: form.username,
        email: form.email,
        roleIds: form.roleIds,
        status: form.status
      })
      ElMessage.success('用户更新成功')
    } else {
      await createUser({
        username: form.username,
        email: form.email,
        password: form.password,
        roleIds: form.roleIds,
        status: form.status
      })
      ElMessage.success('用户创建成功')
    }
    formVisible.value = false
    await loadUsers()
  } catch {
    // 错误提示已由 request.js / mock 统一处理
  } finally {
    submitting.value = false
  }
}

/* ---------------- 分配角色 ---------------- */
const assignVisible = ref(false)
const assignTarget = ref(null)
const assignRoleIds = ref([])

function openAssignRole(row) {
  assignTarget.value = row
  assignRoleIds.value = [...(row.roleIds || [])]
  assignVisible.value = true
}

async function submitAssignRoles() {
  submitting.value = true
  try {
    await assignUserRoles(assignTarget.value.id, assignRoleIds.value)
    ElMessage.success('角色分配成功')
    assignVisible.value = false
    await loadUsers()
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
    await deleteUser(deleteTarget.value.id)
    ElMessage.success('用户已删除')
    deleteVisible.value = false
    if (rows.value.length === 1 && page.value > 1) page.value -= 1
    await loadUsers()
  } catch {
    // 统一错误处理
  } finally {
    submitting.value = false
  }
}

onMounted(() => {
  loadUsers()
  loadRoles()
})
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

.user-table {
  width: 100%;
}

.user-cell {
  display: flex;
  align-items: center;
  gap: var(--rb-spacing-8);
}

.user-cell__name {
  font-size: var(--rb-font-component);
  font-weight: var(--rb-weight-medium);
  color: var(--rb-color-text-primary);
}

.cell-text {
  font-size: var(--rb-font-component);
  color: var(--rb-color-text-secondary);
}

.cell-muted {
  font-size: var(--rb-font-component);
  color: var(--rb-color-text-muted);
}

.role-tags {
  display: flex;
  flex-wrap: wrap;
  gap: var(--rb-spacing-4);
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

.dialog-desc {
  font-size: var(--rb-font-component);
  color: var(--rb-color-text-secondary);
  margin-bottom: var(--rb-spacing-16);
}

.assign-user-info {
  display: flex;
  align-items: center;
  gap: var(--rb-spacing-8);
  padding: var(--rb-spacing-8) 0 var(--rb-spacing-16);
  font-size: var(--rb-font-component);
  color: var(--rb-color-text-primary);
}

.assign-user-info__email {
  color: var(--rb-color-text-secondary);
}

.assign-role-list {
  display: flex;
  flex-direction: column;
  gap: var(--rb-spacing-8);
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