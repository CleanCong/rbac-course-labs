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
| `viewer` | `viewer123` | 只读（user:read / role:read / perm:read / audit:read），用于演示按钮置灰 |
| `auditor` | `auditor123` | 仅 audit:read，用于验证路由守卫与菜单过滤 |

真实后端账号见第六节（admin / alice / bob，密码均为 `password`）。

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
│   ├── verify-full.mjs         # 功能与视觉全量验收（46 项）
│   ├── verify-visual.mjs       # 尺寸规格验收
│   ├── verify-real.mjs         # 真实 HTTP 联调验收（47 项）
│   ├── verify-token.mjs        # JWT 过期分支（TTL 可配置）
│   ├── verify-diff.mjs         # 像素级视觉差异率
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

**切换**：修改 `.env` 中 `VITE_USE_MOCK` 与 `VITE_PROXY_TARGET`。

- `true`：`src/api/mock/adapter.js` 接管所有请求，模拟 120~320ms 网络延迟，数据形状与真实接口一致。
- `false`：走 `src/utils/request.js` 的 Axios 请求，经 Vite 代理转发到 `VITE_PROXY_TARGET`。

**真实后端**在课程仓库根目录的 `src/main/java/com/rbac/web/`（JDK HttpServer + Gson + JWT + CORS），复用实验三的服务、实验四的审计监听器与实验五的代理层：

```bash
# 课程仓库根目录
mvn clean package
run.bat api sqlite        # 或 ./run.sh api sqlite
# 默认 8080；启动时重建表与种子数据
```

真实模式的前端：

```bash
npm run dev:real -- --port 5178
```

真实模式用独立的 `.env.real`（`VITE_USE_MOCK=false`）。不要用 `VITE_USE_MOCK=false npm run dev` 临时覆盖：Vite 加载 `.env.development` 时会把它改回 `true`，在 Windows 上尤其容易误判成“已经切了真实模式”。

真实账号：`admin / password`（全部权限）、`alice / password`（只读 + 改用户）、`bob / password`（已禁用，登录会被拒绝）。

**当前联调状态**：

| 项 | 状态 |
|---|---|
| 前端页面与交互 | ✅ Mock 46 项 + 视觉 28 项自动化验收 |
| Mock 数据层 | ✅ 五个业务页 + 权限树页可独立演示 |
| 真实后端联通（SQLite） | ✅ 登录、用户/角色 CRUD、权限树、审计落库、403/401、权限缓存均通过，`scripts/verify-real.mjs` 47/47 |
| 像素级视觉差异 | ✅ 整页结构差异 2.69%~4.48%（阈值 10%），见 `screenshots/visual-diff/` |
| 真实后端联通（MySQL） | ⏳ 未跑，两族 SQL 同构，待有环境补测 |

真实模式的字段约定：状态为 `ENABLED` / `DISABLED`；角色带 `roleCode`；审计只有六列，界面需要的对象/结果由前端从 `details` 派生；用户删除走 `DELETE /api/users?id=`。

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
| `AUDIT_READ` | `audit:read`（后端 17 号节点，独立于 `perm:read`） |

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

**像素级差异率**（`node scripts/verify-diff.mjs`，同尺寸 1440×900 叠图，Δ>96 记结构差异）：

| 页面 | 整页结构差异 | 宽松差异(Δ>24) |
|---|---|---|
| 登录 | 3.68% | 4.43% |
| 用户管理 | 3.83% | 5.15% |
| 角色管理 | 2.69% | 3.96% |
| 审计日志 | 4.48% | 6.38% |
| 系统框架（仅外壳） | 3.26% | 4.45% |

差异主要来自表格样例数据条数与分页文案（设计稿 28 条，Mock 8 条）、审计统计卡数值，以及设计稿的“操作区（预留）”占位在实现里换成了真实按钮。对比图在 `screenshots/visual-diff/*-diff.png`。

## 九、验收

```bash
# 功能全量验收（需先启动 dev server）
node scripts/verify-full.mjs

# 视觉尺寸与权限联动验收
node scripts/verify-visual.mjs

# 生成 12 张验收截图
node scripts/capture-screenshots.mjs
```

当前结果：**功能 46/46，视觉 28/28，真实联调 47/47，构建通过**。脚本失败时都会返回非零退出码。

## 十、已知限制

1. 真实联调只在 SQLite 上跑过，MySQL 待有环境补测；后端启动时会重建表与种子数据，不适合保存长期数据；
2. 审计权限已独立为 `audit:read`（后端 17 号节点）；JWT 密钥是开发用默认值，部署时应通过 `-Drbac.jwt.secret` 覆盖，TTL 可用 `-Drbac.jwt.ttl`（秒）调整；
3. Figma 与前端存在像素级细微差异（字体渲染、Element Plus 内置内边距），已通过主题覆盖尽量收敛；
4. 个人资料菜单项为预留入口，未实现独立页面（实验未要求）；
5. 未做移动端适配，当前按 1440 桌面设计还原。

完整报告见 `docs/REPORT.md`：Figma 设计稿截图、前端架构图、API 与守卫实现、测试记录、问题与解决。
