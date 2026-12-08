# Figma → Vue 组件映射表

> 设计来源：`RBAC — Foundation & Authentication` 与 `RBAC — Administration` 两个 Figma 文件。
> 说明：Figma 变量与组件是**文件级**的，两个文件之间无法直接复用变量绑定或组件实例。
> 因此前端在 `src/styles/variables.css` 中重建了统一的 Design Tokens，并把外观相同的组件统一实现为公共组件。

## 一、页面映射

| Figma 页面 / Frame | Vue 文件 | 路由 |
|---|---|---|
| `01 — Login` / `Login / Desktop 1440` | `src/views/Login.vue` | `/login` |
| `02 — System Layout` / `System Layout / Desktop 1440` | `src/layouts/AdminLayout.vue` | 布局容器 |
| `01 — User Management` / `User Management / Desktop 1440` | `src/views/UserManagement.vue` | `/users` |
| `02 — Role Management` / `Role Management / Desktop 1440` | `src/views/RoleManagement.vue` | `/roles` |
| `03 — Audit Log` / `Audit Log / Desktop 1440` | `src/views/AuditLog.vue` | `/audit` |
| （System Layout 的工作概览入口） | `src/views/Overview.vue` | `/overview` |
| （复用角色管理的权限树组件，3.5 的独立页面） | `src/views/PermissionTree.vue` | `/permissions` |

说明两个容易被误读的页面：

- `src/views/PermissionTree.vue` 对应任务书 3.5/4.2 里要求的 `views/permission/PermissionTreePage.vue`（路由 `/permissions`，`permission:view`），是按手册补齐的页面，不是额外扩展；
- `src/views/Overview.vue` 是工作概览入口（菜单第一项），属实现补充，不替代五个核心页面。

### 设计稿截图

全部 22 张截图（含各状态）在 `images/figma/`，主页面：

| 页面 | 设计稿 |
|---|---|
| 登录 | ![登录](images/figma/login-main.png) |
| 系统框架 | ![系统框架](images/figma/layout-main.png) |
| 用户管理 | ![用户管理](images/figma/users-main.png) |
| 角色管理 | ![角色管理](images/figma/roles-main.png) |
| 审计日志 | ![审计日志](images/figma/audit-main.png) |

## 二、公共组件映射

| Figma 组件 | Vue 组件 | 关键规格 |
|---|---|---|
| `Button`（Primary/Secondary/Danger/Disabled） | `components/common/BaseButton.vue` | 高 44、padding 12/16、圆角 8、14px Medium |
| `Button / Loading` | `BaseButton` 的 `loading` 属性 | 白色旋转弧 + 「登录中…」 |
| `Input`（Default/Focus/Error/Disabled） | Element Plus `el-input` + 主题覆盖 | 高 42、padding 0/12、圆角 8、13px |
| `Select` | `el-select` + 主题覆盖 | 高 42、圆角 8、右箭头 |
| `Checkbox`（Unchecked/Checked/Indeterminate/Disabled） | `el-checkbox` + 主题覆盖 | 16×16、圆角 4、主色填充 |
| `Status Badge`（Success/Warning/Danger/Info） | `components/common/StatusBadge.vue` | padding 8、圆角 10、11px Medium、白字 |
| `User Status Badge`（启用/禁用） | `StatusBadge` 的 `tone="success"/"danger"` | 同上 |
| `Role Tag` | `StatusBadge` 的 `tone="subtle"` | subtle 底 + 主色字 |
| `Table Header` | `el-table` 表头主题覆盖 | 高 40、11px SemiBold、canvas 底 |
| `Table Row` | `el-table` 行主题覆盖 | 高 56、13px、底部分隔线 |
| `Dialog Shell` | `el-dialog` + 主题覆盖 | 圆角 12、padding 24、标题 18px SemiBold |
| `Pagination` | `el-pagination` + 主题覆盖 | 32×32 按钮、圆角 8、统一描边 |
| `Brand Logo` | `AppHeader` / `Login` 内的 `.brand-logo` | 56×56（登录）/ 32×32（Header）、圆角 12/8、主色 |
| `Header` | `components/layout/AppHeader.vue` | 高 64、padding 0/24、底部 1px 分隔线 |
| `Sidebar` | `components/layout/AppSidebar.vue` | 宽 240、padding 16、白底右描边 |
| `Sidebar Menu Item`（4 状态） | `AppSidebar` 的 `.menu-item`（含 `.is-active`） | 208×40、图标 16 + gap 12、Active 用 subtle 底 |
| `Breadcrumb` | `components/layout/AppBreadcrumb.vue` | 高 32、gap 8、当前级 Medium |
| `User Menu / Closed` | `components/layout/UserMenu.vue`（收起） | 头像 36 + 姓名 13 + 角色 11 + 箭头 |
| `User Menu / Open` | `components/layout/UserMenu.vue`（展开） | 弹窗宽 200、圆角 12、条目 padding 10 |
| `Main Content Container` | `AdminLayout` 的 `.page-content` | 内容宽 1136、白底容器 |

## 三、业务组件映射

| Figma 组件 / 区域 | Vue 实现 | 说明 |
|---|---|---|
| `User Table` / `User Table Row` | `UserManagement.vue` + `el-table` | 列：用户（头像+姓名）/ 邮箱 / 角色标签 / 状态 / 操作 |
| `User Search Toolbar` | `UserManagement.vue` 的 `.toolbar` | 搜索框 320 + 新增按钮 |
| `Add User Dialog` | `el-dialog` + `el-form` | 用户名/邮箱/密码/确认密码/角色/状态 |
| `Edit User Dialog` | 同上（复用同一弹窗，`isEdit` 切换） | 回显数据，密码不展示 |
| `Assign Role Dialog` | `el-dialog` + `el-checkbox-group` | 四个角色多选 |
| `Delete Confirmation` | `el-dialog` + 危险按钮 | 影响说明文案 |
| `Role Table` / `Role Table Row` | `RoleManagement.vue` + `el-table` | 名称+描述 / 标识 / 用户数 / 权限数 / 创建时间 / 操作 |
| `Role Search Toolbar` | 同上 `.toolbar` | 搜索框 320 + 新增角色 |
| `Permission Tree`（三层） | `components/business/PermissionTree.vue` | `el-tree`，全展开，父子联动产生半选 |
| `Tree Checkbox`（3 状态） | `el-tree` 内置 checkbox | Unchecked / Checked / Indeterminate |
| `Assign Permissions Dialog` | `RoleManagement.vue` | 宽 560、当前角色标签 + 权限树 + 底部按钮 |
| `Audit Filter Toolbar` | `AuditLog.vue` 的 `.filter-toolbar` | 搜索 + 类型 + 结果 + 时间范围 + 查询/重置 |
| `Audit Statistics` | `AuditLog.vue` 的 `.statistics` | 三张统计卡：总数/成功/失败 |
| `Audit Table` / `Audit Table Row` | `AuditLog.vue` + `el-table` | 时间/操作人/类型/内容/对象/IP/结果/操作 |
| `Audit Result Badge` | `StatusBadge` 的 success/danger | 成功/失败 |
| `Log Detail Dialog` | `AuditLog.vue` 的详情弹窗 | 结构化「标签-值」信息区，失败时展示失败原因 |
| `Loading State` | `v-loading` 指令 | 表格加载遮罩 |
| `Empty State` | `el-table` 的 `#empty` 插槽 | 图标 + 提示 + 清除筛选按钮 |

## 四、状态覆盖对照

| 设计稿状态 | 前端实现 |
|---|---|
| Login / Default | `/login` 初始态 |
| Login / Error | 输入错误账号密码后 `errorMessage` + 红色描边 |
| Login / Loading | 提交时按钮 `loading` 态 + 「登录中…」 |
| User / Default | `/users` |
| User / Search | 搜索框输入 + Enter |
| User / Add / Edit / Assign Role / Delete | 对应四个弹窗 |
| User / Permission Disabled | `viewer` 账号登录，按钮 `disabled` |
| Role / Default / Search | `/roles` |
| Role / Assign Permissions（含半选） | 系统管理员角色，权限树自动产生 Indeterminate |
| Role / Permission Disabled | `viewer` 账号，操作列置灰 |
| Audit / Default / Filtered | `/audit` 与筛选栏 |
| Audit / Log Detail / Failed Log | 详情弹窗（失败日志含「失败原因」行） |
| Audit / Loading / Empty | `v-loading` 与空状态插槽 |
| Sidebar / Active | 路由 `meta.menuKey` 驱动 `.is-active` |
| User Menu / Open | 点击头像展开 |
