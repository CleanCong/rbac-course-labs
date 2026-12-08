<template>
  <div class="data-table" v-loading="loading" element-loading-text="加载中…">
    <!-- 工具栏：搜索 + 右侧操作 -->
    <div class="data-table__toolbar">
      <div class="toolbar-search">
        <el-icon class="toolbar-search__icon" :size="16"><Search /></el-icon>
        <el-input
          v-model="keywordModel"
          class="toolbar-search__input"
          :placeholder="searchPlaceholder"
          clearable
          @keyup.enter="emitSearch"
          @clear="emitSearch"
        />
      </div>
      <div class="data-table__toolbar-actions">
        <slot name="toolbar-actions" />
      </div>
    </div>

    <!-- 表格 -->
    <el-table :data="rows" style="width: 100%" :empty-text="emptyText">
      <slot />
      <template #empty>
        <div class="table-empty">
          <el-icon :size="24"><DocumentDelete /></el-icon>
          <p>{{ emptyText }}</p>
        </div>
      </template>
    </el-table>

    <!-- 分页 -->
    <div v-if="showPagination" class="data-table__pagination">
      <span class="pagination-total">共 {{ total }} 条</span>
      <el-pagination
        :current-page="page"
        :page-size="size"
        :total="total"
        layout="prev, pager, next"
        background
        @current-change="handlePageChange"
      />
      <span class="pagination-size">每页 {{ size }} 条</span>
    </div>
  </div>
</template>

<script setup>
/**
 * DataTable — 统一的数据表格外壳
 * -------------------------------------------------------------------------
 * 对应 Figma：User Table / Role Table / Audit Table 的公共结构
 *   - 工具栏：搜索框（240 宽）+ 右侧操作按钮
 *   - 表格：表头 40 高、行高 56、无斑马纹
 *   - 分页：左侧总数、中间页码、右侧每页条数
 *
 * 列定义由父页面通过默认 slot 传入 <el-table-column>，实现「公共外壳 + 业务列」分离。
 */
import { ref, watch } from 'vue'
import { Search, DocumentDelete } from '@element-plus/icons-vue'

const props = defineProps({
  rows: { type: Array, default: () => [] },
  total: { type: Number, default: 0 },
  page: { type: Number, default: 1 },
  size: { type: Number, default: 10 },
  loading: { type: Boolean, default: false },
  searchPlaceholder: { type: String, default: '搜索' },
  emptyText: { type: String, default: '暂无数据' },
  showPagination: { type: Boolean, default: true },
  keyword: { type: String, default: '' }
})

const emit = defineEmits(['update:keyword', 'search', 'page-change'])

const keywordModel = ref(props.keyword)

watch(
  () => props.keyword,
  (val) => {
    keywordModel.value = val
  }
)

watch(keywordModel, (val) => emit('update:keyword', val))

function emitSearch() {
  emit('search', keywordModel.value)
}

function handlePageChange(nextPage) {
  emit('page-change', nextPage)
}
</script>

<style scoped>
.data-table {
  display: flex;
  flex-direction: column;
  gap: var(--rb-spacing-16);
  width: 100%;
  min-width: 0;
}

.data-table__toolbar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--rb-spacing-16);
  height: 56px;
}

.toolbar-search {
  position: relative;
  display: flex;
  align-items: center;
  gap: var(--rb-spacing-8);
}

.toolbar-search__icon {
  color: var(--rb-color-text-muted);
  flex-shrink: 0;
}

.toolbar-search__input {
  width: 320px;
}

.data-table__toolbar-actions {
  display: flex;
  align-items: center;
  gap: var(--rb-spacing-12);
  margin-left: auto;
}

.data-table__pagination {
  display: flex;
  align-items: center;
  gap: var(--rb-spacing-16);
  padding-top: var(--rb-spacing-8);
}

.pagination-total,
.pagination-size {
  font-size: var(--rb-font-caption);
  color: var(--rb-color-text-secondary);
  white-space: nowrap;
}

.pagination-total {
  margin-right: auto;
}

.table-empty {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: var(--rb-spacing-12);
  padding: var(--rb-spacing-32) 0;
  color: var(--rb-color-text-muted);
}

.table-empty p {
  font-size: var(--rb-font-component);
  color: var(--rb-color-text-secondary);
}
</style>