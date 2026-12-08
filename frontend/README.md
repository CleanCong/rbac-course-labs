# RBAC Access Console — 前端项目

> 软件体系结构课程 **实验六**：将 Figma 完成的 RBAC 设计稿转换为可运行的 Vue 3 前端。
> 对接实验一~五的 Java 后端（单例/抽象工厂/组合/观察者/代理五种模式）。

---

## 一、技术栈

| 项 | 版本 | 说明 |
|---|---|---|
| Vue | 3.5+ | Composition API + `<script setup>` |
| Element Plus | 2.8+ | UI 组件库，已做主题覆盖以贴合 Figma 设计 |
| Vue Router | 4.4+ | 含全局守卫与 redirect 保留 |
| Pinia | 2.2+ | 认证状态与权限码管理 |
| Axios | 1.7+ | 统一封装，拦截器处理 JWT 与错误 |
| Vite | 5.4+ | 开发与构建 |

## 二、快速开始

```bash
# 1. 安装依赖
npm install

# 2. 复制环境变量
copy .env.example .env.development

# 3. 启动开发服务器
npm run dev
```

打开 http://127.0.0.1:5178/

### 演示账号（Mock 模式）

| 账号 | 密码 | 权限 |
|---|---|---|
| `admin` | `admin123` | 全部权限，可演示增删改查 |
| `viewer` | `viewer123` | 只读（user:read / role:read / perm:read），用于演示按钮置灰 |
| `auditor` | `auditor123` | 仅 perm:read，用于验证路由守卫与菜单过滤 |

## 三、目录结构

```
rbac-admin/
├── src/
│   ├── api/                    # 接口层（按业务模块拆分）
│   │   ├── mode.js             # Mock / 真实模式开关
│   │   ├── auth.js             # 登录、登出
│   │   ├── user.js             # 用户 CRUD + 分配角色
│   │   ├── role.js             # 角色 CRUD + 分配权限
│   │   ├── permission.js       # 权限树（组合模式）
│   │   ├── audit.js            # 审计日志 + 统计 + 详情
│   │   └── mock/
│   │       ├── database.js     # Mock 种子数据（对齐后端 model）
│   │       └── adapter.js      # Mock 适配器（模拟后端契约与延迟）
│   ├── components/
│   │   ├── layout/             # AppHeader / AppSidebar / AppBreadcrumb / UserMenu
│   │   ├── common/             # BaseButton / StatusBadge / UserAvatar
│   │   └── business/           # PermissionTree / DataTable
│   ├── layouts/
│   │   └── AdminLayout.vue     # 统一系统框架（Header + Sidebar + MainArea）
│   ├── router/
│   │   └── index.js            # 路由 + 全局守卫
│   ├── stores/
│   │   └── auth.js             # 认证状态 + 权限码
│   ├── styles/
│   │   ├── variables.css       # Design Tokens（来自 Figma）
│   │   ├── reset.css           # 基础重置
│   │   └── global.css          # 全局样式 + Element Plus 主题覆盖
│   ├── utils/
│   │   ├── request.js          # Axios 封装（拦截器）
│   │   └── permission.js       # 权限码工具
│   ├── views/
│   │   ├── Login.vue           # 登录页
│   │   ├── Overview.vue        # 工作概览
│   │   ├── UserManagement.vue  # 用户管理
│   │   ├── RoleManagement.vue  # 角色管理
│   │   ├── PermissionTree.vue  # 权限树（只读）
│   │   └── AuditLog.vue        # 审计日志
│   ├── App.vue
│   └── main.js
├── scripts/                    # 验收脚本（Edge 自动化）
│   ├── verify-full.mjs         # 功能与视觉全量验收（44 项）
│   ├── verify-visual.mjs       # 尺寸规格验收
│   └── capture-screenshots.mjs # 批量截图
├── docs/images/figma/          # Figma 设计稿截图（22 张）
├── docs/REPORT.md              # 实验报告（设计稿、架构图、实现说明）
├── screenshots/acceptance/     # 验收截图（12 张）
├── .env.example
├── vite.config.js
└── package.json
```

## 四、环境变量

| 变量 | 默认 | 说明 |
|---|---|---|
| `VITE_API_BASE_URL` | `/api` | 后端基地址；**禁止在业务代码中硬编码** |
| `VITE_USE_MOCK` | `true` | `true` 走 Mock，`false` 走真实 HTTP |
| `VITE_PROXY_TARGET` | `http://127.0.0.1:8080` | 开发代理目标（解决跨域） |

## 五、API 契约

所有接口统一响应结构：

```json
{ "success": true, "data": {}, "message": "ok" }
```

分页参数统一 `page`（从 1 开始）、`size`；字段统一 camelCase。

| 方法 | 路径 | 说明 | 对应实验 |
|---|---|---|---|
| POST | `/api/auth/login` | 登录，返回 token + user + permissions | 实验五（代理层） |
| POST | `/api/auth/logout` | 登出 | — |
| GET | `/api/users` | 用户列表（分页/搜索） | 实验三 UserService |
| POST | `/api/users` | 新增用户 | 实验三 |
| PUT | `/api/users` | 更新用户 | 实验三 |
| DELETE | `/api/users?id=` | 删除用户 | 实验三 |
| PUT | `/api/users/roles` | 分配用户角色 | 实验三 |
| GET | `/api/roles` | 角色列表 | 实验三 RoleService |
| POST | `/api/roles` | 新增角色 | 实验三 |
| PUT | `/api/roles` | 更新角色 | 实验三 |
| DELETE | `/api/roles?id=` | 删除角色 | 实验三 |
| PUT | `/api/roles/permissions` | 分配角色权限 | 实验三 |
| GET | `/api/permissions/tree` | 权限树 | 实验二 组合模式 |
| GET | `/api/audit/logs` | 审计日志（时间倒序） | 实验四 观察者 |
| GET | `/api/audit/statistics` | 日志统计 | 实验四 |
| GET | `/api/audit/logs/{id}` | 日志详情 | 实验四 |

## 六、Mock 与真实模式

**切换**：修改 `.env` 中 `VITE_USE_MOCK`。

- `true`：`src/api/mock/adapter.js` 接管所有请求，模拟 120~320ms 网络延迟，数据对齐后端 `model` 包字段。
- `false`：走 `src/utils/request.js` 的真实 Axios 请求，需 `VITE_PROXY_TARGET` 指向可用后端。

**当前联调状态（如实说明）**：

| 项 | 状态 |
|---|---|
| 前端页面与交互 | ✅ 已实现并通过 44 项自动化验收 |
| Mock 数据层 | ✅ 完整可用，五个业务页 + 权限树页可独立演示 |
| 真实后端联通 | ❌ **未联调** |

> 原因：实验一~五的仓库（`CleanCong/rbac-course-labs`）为 **纯 Java 服务层库**，未包含 Web 层（无 Controller / 无 HTTP 入口），实验六要求的前端 REST 接口尚不存在。
> 因此本项目的 API 契约依据实验六任务书设计，Mock 层严格对齐后端 model 字段，待后端补上 Web 层后只需将 `VITE_USE_MOCK` 置为 `false` 即可切换。

## 七、权限控制

**原则**：前端只根据后端下发的权限码控制 UI 显隐/禁用，**不做任何授权决策**。

- 登录响应携带 `permissions: string[]`（由实验五代理层 `getPermissionCodes` 计算）；
- 页面通过 `auth.can('user:add')` 控制按钮可用性，路由通过 `meta.permission` 控制页面进入；
- 侧边栏与概览入口使用同一套权限码过滤；
- 真正的安全校验在实验五后端代理层（`@RequiresPermission` + JDK 动态代理）。

权限码与实验五 `PermissionCodes` 对齐：

| 前端常量 | 权限码 |
|---|---|
| `USER_READ` / `USER_ADD` / `USER_UPDATE` / `USER_DELETE` | `user:read` / `user:add` / `user:update` / `user:delete` |
| `USER_ASSIGN_ROLE` | `perm:assign` |
| `ROLE_READ` / `ROLE_ADD` / `ROLE_UPDATE` / `ROLE_DELETE` | `role:read` / `role:add` / `role:update` / `role:delete` |
| `ROLE_ASSIGN_PERMISSION` | `role:assign` |
| `PERM_READ` | `perm:read` |
| `AUDIT_READ` | `perm:read`（暂借，后端补审计权限码后改一处） |

完整清单见 `src/utils/permission.js`。

## 八、视觉还原

设计 Tokens 全部来自 Figma 读取结果，落在 `src/styles/variables.css`：

| 类别 | 值 |
|---|---|
| 品牌色 | `#536DFE` / hover `#4056D6` / subtle `#EEF1FF` |
| 背景 | canvas `#F8F9FB` / surface `#FFFFFF` |
| 文字 | `#171B24` / `#626A78` / `#9298A5` |
| 边框 | `#F0F1F4` |
| 状态色 | success `#269B70` / warning `#D69A36` / danger `#D95555` / info `#5288D8` |
| 间距 | 4px 网格（4/8/12/16/24/32） |
| 圆角 | 4/8/10/12 |

**关键尺寸**（对齐 Figma 主 Frame 1440×900）：Header 64、Sidebar 240、MainArea 内边距 32、内容宽 1136、表头 40、行高 56、控件高 42、按钮高 40。

## 九、验收

```bash
# 功能全量验收（需先启动 dev server）
node scripts/verify-full.mjs

# 视觉尺寸与权限联动验收
node scripts/verify-visual.mjs

# 生成 12 张验收截图
node scripts/capture-screenshots.mjs
```

当前结果：**功能 44/44，视觉 28/28，构建通过**。两个脚本失败时都会返回非零退出码。

## 十、已知限制

1. 未与真实后端联调（见第六节说明），Mock 数据为演示用途；
2. 后端 `permissions` 表暂无审计权限码，审计页暂借 `perm:read`，集中声明在 `src/utils/permission.js`；
3. Figma 与前端存在像素级细微差异（字体渲染、Element Plus 内置内边距），已通过主题覆盖尽量收敛；
4. 个人资料菜单项为预留入口，未实现独立页面（实验未要求）；
5. 未做移动端适配，当前按 1440 桌面设计还原。

完整报告见 `docs/REPORT.md`：Figma 设计稿截图、前端架构图、API 与守卫实现、测试记录、问题与解决。
