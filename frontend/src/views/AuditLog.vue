<template>
  <div class="page">
    <!-- ==================== 筛选工具栏 ==================== -->
    <div class="filter-toolbar">
      <div class="filter-item">
        <div class="filter-item__control">
          <el-icon :size="16" class="filter-item__icon"><Search /></el-icon>
          <el-input
            v-model="filters.operator"
            class="filter-item__input"
            placeholder="搜索操作人"
            clearable
            @keyup.enter="handleQuery"
          />
        </div>
      </div>

      <el-select v-model="filters.eventType" class="filter-select" placeholder="操作类型" clearable>
        <el-option label="全部操作" value="" />
        <el-option label="登录成功" value="LOGIN_SUCCESS" />
        <el-option label="登录失败" value="LOGIN_FAILURE" />
        <el-option label="创建角色" value="ROLE_CREATE" />
        <el-option label="修改角色" value="ROLE_UPDATE" />
        <el-option label="删除角色" value="ROLE_DELETE" />
        <el-option label="分配角色" value="ROLE_ASSIGN" />
        <el-option label="分配权限" value="PERMISSION_ASSIGN" />
        <el-option label="安全校验" value="SECURITY_AUDIT" />
      </el-select>

      <el-select v-model="filters.result" class="filter-select" placeholder="操作结果" clearable>
        <el-option label="全部结果" value="" />
        <el-option label="成功" value="SUCCESS" />
        <el-option label="失败" value="FAILED" />
      </el-select>

      <el-select v-model="filters.range" class="filter-select" placeholder="时间范围" clearable>
        <el-option label="最近 24 小时" value="24H" />
        <el-option label="最近 7 天" value="7D" />
        <el-option label="最近 30 天" value="30D" />
        <el-option label="自定义时间范围" value="CUSTOM" />
      </el-select>

      <div class="filter-actions">
        <BaseButton variant="primary" :loading="loading" @click="handleQuery">查询</BaseButton>
        <BaseButton variant="secondary" @click="handleReset">重置</BaseButton>
      </div>
    </div>

    <!-- 自定义时间范围 -->
    <div v-if="filters.range === 'CUSTOM'" class="custom-range">
      <el-date-picker
        v-model="filters.dateRange"
        type="datetimerange"
        range-separator="至"
        start-placeholder="开始时间"
        end-placeholder="结束时间"
        value-format="YYYY-MM-DD HH:mm:ss"
        style="width: 420px"
      />
    </div>

    <!-- ==================== 统计区 ==================== -->
    <div class="statistics">
      <div class="stat-card">
        <span class="stat-card__label">日志总数</span>
        <span class="stat-card__value">{{ statistics.total }}</span>
      </div>
      <div class="stat-card">
        <span class="stat-card__label">成功操作</span>
        <span class="stat-card__value stat-card__value--success">{{ statistics.success }}</span>
      </div>
      <div class="stat-card">
        <span class="stat-card__label">失败操作</span>
        <span class="stat-card__value stat-card__value--danger">{{ statistics.failed }}</span>
      </div>
    </div>

    <!-- ==================== 日志表格 ==================== -->
    <el-table
      v-loading="loading"
      :data="rows"
      class="audit-table"
      :empty-text="emptyText"
    >
      <el-table-column label="操作时间" width="180">
        <template #default="{ row }">
          <span class="cell-text">{{ row.eventTime }}</span>
        </template>
      </el-table-column>

      <el-table-column label="操作人" width="170">
        <template #default="{ row }">
          <div class="operator-cell">
            <UserAvatar :name="row.operatorName" size="sm" />
            <span class="operator-cell__name">{{ row.operatorName }}</span>
          </div>
        </template>
      </el-table-column>

      <el-table-column label="操作类型" width="130">
        <template #default="{ row }">
          <span class="cell-text">{{ eventTypeLabel(row.eventType) }}</span>
        </template>
      </el-table-column>

      <el-table-column label="操作内容" min-width="240" show-overflow-tooltip>
        <template #default="{ row }">
          <span class="cell-text">{{ row.action }}</span>
        </template>
      </el-table-column>

      <el-table-column label="操作对象" width="150">
        <template #default="{ row }">
          <span class="cell-text">{{ row.targetName }}</span>
        </template>
      </el-table-column>

      <el-table-column label="IP 地址" width="140">
        <template #default="{ row }">
          <span class="cell-text">{{ row.ipAddress }}</span>
        </template>
      </el-table-column>

      <el-table-column label="操作结果" width="110">
        <template #default="{ row }">
          <StatusBadge
            :tone="row.result === 'SUCCESS' ? 'success' : 'danger'"
            :label="row.result === 'SUCCESS' ? '成功' : '失败'"
          />
        </template>
      </el-table-column>

      <el-table-column label="操作" width="120">
        <template #default="{ row }">
          <button
            class="row-action"
            type="button"
            :disabled="!canViewDetail"
            @click="openDetail(row)"
          >
            查看详情
          </button>
        </template>
      </el-table-column>

      <template #empty>
        <div class="table-empty">
          <el-icon :size="24"><DocumentDelete /></el-icon>
          <p>{{ emptyText }}</p>
          <p v-if="hasActiveFilter" class="table-empty__hint">尝试清除筛选条件后重试</p>
          <BaseButton v-if="hasActiveFilter" variant="secondary" @click="handleReset">
            清除筛选
          </BaseButton>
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

    <!-- ==================== 日志详情弹窗 ==================== -->
    <el-dialog v-model="detailVisible" title="日志详情" width="480px">
      <div v-if="detail" class="detail-list">
        <div class="detail-row">
          <span class="detail-row__label">日志 ID</span>
          <span class="detail-row__value">{{ detail.logCode }}</span>
        </div>
        <div class="detail-row">
          <span class="detail-row__label">操作时间</span>
          <span class="detail-row__value">{{ detail.eventTime }}</span>
        </div>
        <div class="detail-row">
          <span class="detail-row__label">操作人</span>
          <span class="detail-row__value">{{ detail.operatorName }}（{{ detail.operatorEmail }}）</span>
        </div>
        <div class="detail-row">
          <span class="detail-row__label">操作类型</span>
          <span class="detail-row__value">{{ eventTypeLabel(detail.eventType) }}</span>
        </div>
        <div class="detail-row">
          <span class="detail-row__label">操作结果</span>
          <span class="detail-row__value">
            <StatusBadge
              :tone="detail.result === 'SUCCESS' ? 'success' : 'danger'"
              :label="detail.result === 'SUCCESS' ? '成功' : '失败'"
            />
          </span>
        </div>
        <div class="detail-row">
          <span class="detail-row__label">IP 地址</span>
          <span class="detail-row__value">{{ detail.ipAddress }}</span>
        </div>
        <div class="detail-row">
          <span class="detail-row__label">操作对象</span>
          <span class="detail-row__value">{{ detail.targetName }}</span>
        </div>
        <div class="detail-row">
          <span class="detail-row__label">操作描述</span>
          <span class="detail-row__value">{{ detail.description }}</span>
        </div>
        <div v-if="detail.failReason" class="detail-row">
          <span class="detail-row__label">失败原因</span>
          <span class="detail-row__value detail-row__value--danger">{{ detail.failReason }}</span>
        </div>
        <div class="detail-row">
          <span class="detail-row__label">详细信息</span>
          <span class="detail-row__value detail-row__value--muted">{{ detail.detail }}</span>
        </div>
      </div>

      <template #footer>
        <BaseButton variant="secondary" @click="detailVisible = false">关闭</BaseButton>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
/**
 * AuditLog — 对应 Figma「03 — Audit Log / Desktop 1440」
 * 功能：筛选（操作人/类型/结果/时间范围）、统计摘要、日志表格（时间倒序）、分页、详情弹窗
 * 权限：查看详情按钮依据 perm:read（审计暂借）禁用
 */
import { ref, reactive, computed, onMounted } from 'vue'
import { Search, DocumentDelete } from '@element-plus/icons-vue'
import BaseButton from '@/components/common/BaseButton.vue'
import StatusBadge from '@/components/common/StatusBadge.vue'
import UserAvatar from '@/components/common/UserAvatar.vue'
import { getAuditLogs, getAuditStatistics, getAuditLogDetail } from '@/api/audit'
import { PERMISSIONS } from '@/utils/permission'
import { useAuthStore } from '@/stores/auth'

const auth = useAuthStore()
const canViewDetail = computed(() => auth.can(PERMISSIONS.AUDIT_READ))

const loading = ref(false)
const rows = ref([])
const total = ref(0)
const page = ref(1)
const size = ref(10)

const statistics = reactive({ total: 0, success: 0, failed: 0 })

const filters = reactive({
  operator: '',
  eventType: '',
  result: '',
  range: '24H',
  dateRange: []
})

const EVENT_TYPE_LABEL = {
  LOGIN_SUCCESS: '登录成功',
  LOGIN_FAILURE: '登录失败',
  ROLE_CREATE: '创建角色',
  ROLE_UPDATE: '修改角色',
  ROLE_DELETE: '删除角色',
  ROLE_ASSIGN: '分配角色',
  ROLE_REVOKE: '收回角色',
  PERMISSION_ASSIGN: '分配权限',
  PERMISSION_REVOKE: '收回权限',
  SECURITY_AUDIT: '安全校验'
}

function eventTypeLabel(type) {
  return EVENT_TYPE_LABEL[type] || type || '—'
}

const hasActiveFilter = computed(
  () =>
    Boolean(filters.operator) ||
    Boolean(filters.eventType) ||
    Boolean(filters.result) ||
    filters.range !== '24H'
)

const emptyText = computed(() =>
  hasActiveFilter.value ? '没有匹配的日志记录' : '暂无可显示的审计日志'
)

function buildQuery() {
  const query = {
    page: page.value,
    size: size.value,
    operator: filters.operator,
    eventType: filters.eventType,
    result: filters.result,
    range: filters.range
  }
  if (filters.range === 'CUSTOM' && Array.isArray(filters.dateRange) && filters.dateRange.length === 2) {
    query.startTime = filters.dateRange[0]
    query.endTime = filters.dateRange[1]
  }
  return query
}

async function loadLogs() {
  loading.value = true
  try {
    const data = await getAuditLogs(buildQuery())
    rows.value = data.list || []
    total.value = data.total || 0
  } catch {
    rows.value = []
    total.value = 0
  } finally {
    loading.value = false
  }
}

async function loadStatistics() {
  try {
    const data = await getAuditStatistics()
    statistics.total = data.total || 0
    statistics.success = data.success || 0
    statistics.failed = data.failed || 0
  } catch {
    // 统计失败不影响列表
  }
}

function handleQuery() {
  page.value = 1
  loadLogs()
}

function handleReset() {
  filters.operator = ''
  filters.eventType = ''
  filters.result = ''
  filters.range = '24H'
  filters.dateRange = []
  page.value = 1
  loadLogs()
}

function handlePageChange(nextPage) {
  page.value = nextPage
  loadLogs()
}

/* ---------------- 详情 ---------------- */
const detailVisible = ref(false)
const detail = ref(null)

async function openDetail(row) {
  try {
    const data = await getAuditLogDetail(row.id)
    detail.value = data
    detailVisible.value = true
  } catch {
    // 统一错误处理
  }
}

onMounted(() => {
  loadLogs()
  loadStatistics()
})
</script>

<style scoped>
.page {
  display: flex;
  flex-direction: column;
  gap: var(--rb-spacing-16);
  min-width: 0;
}

/* 筛选工具栏 */
.filter-toolbar {
  display: flex;
  align-items: center;
  gap: var(--rb-spacing-12);
  flex-wrap: wrap;
}

.filter-item__control {
  display: flex;
  align-items: center;
  gap: var(--rb-spacing-8);
}

.filter-item__icon {
  color: var(--rb-color-text-muted);
}

.filter-item__input {
  width: 220px;
}

.filter-select {
  width: 160px;
}

.filter-actions {
  display: flex;
  align-items: center;
  gap: var(--rb-spacing-8);
  margin-left: auto;
}

.custom-range {
  display: flex;
  align-items: center;
}

/* 统计区 */
.statistics {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: var(--rb-spacing-16);
}

.stat-card {
  display: flex;
  flex-direction: column;
  gap: var(--rb-spacing-4);
  padding: var(--rb-spacing-16);
  background: var(--rb-color-bg-canvas);
  border-radius: var(--rb-radius-8);
}

.stat-card__label {
  font-size: var(--rb-font-caption);
  color: var(--rb-color-text-secondary);
}

.stat-card__value {
  font-size: 20px;
  font-weight: var(--rb-weight-semibold);
  color: var(--rb-color-text-primary);
}

.stat-card__value--success {
  color: var(--rb-color-status-success);
}

.stat-card__value--danger {
  color: var(--rb-color-status-danger);
}

/* 表格 */
.cell-text {
  font-size: var(--rb-font-component);
  color: var(--rb-color-text-secondary);
}

.operator-cell {
  display: flex;
  align-items: center;
  gap: var(--rb-spacing-8);
}

.operator-cell__name {
  font-size: var(--rb-font-component);
  font-weight: var(--rb-weight-medium);
  color: var(--rb-color-text-primary);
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

.row-action:disabled {
  color: var(--rb-color-text-muted);
  cursor: not-allowed;
  opacity: 0.55;
}

.row-action:not(:disabled):hover {
  text-decoration: underline;
}

.table-empty {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: var(--rb-spacing-8);
  padding: var(--rb-spacing-32) 0;
  color: var(--rb-color-text-muted);
}

.table-empty__hint {
  font-size: var(--rb-font-caption);
  color: var(--rb-color-text-secondary);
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

/* 详情弹窗 */
.detail-list {
  display: flex;
  flex-direction: column;
  gap: var(--rb-spacing-12);
}

.detail-row {
  display: flex;
  align-items: flex-start;
  gap: var(--rb-spacing-12);
}

.detail-row__label {
  width: 72px;
  flex-shrink: 0;
  font-size: var(--rb-font-caption);
  color: var(--rb-color-text-muted);
  line-height: 1.6;
}

.detail-row__value {
  flex: 1;
  min-width: 0;
  font-size: var(--rb-font-component);
  color: var(--rb-color-text-primary);
  line-height: 1.6;
  word-break: break-word;
}

.detail-row__value--danger {
  color: var(--rb-color-status-danger);
}

.detail-row__value--muted {
  color: var(--rb-color-text-secondary);
}
</style>