# 实验六 前端对接与界面实现 报告

> 软件体系结构课程 · 2026 学年
> 项目：RBAC Access Console（Vue 3.5 + Element Plus 2.8 + Pinia + Vue Router 4 + Axios）
> 设计来源：Figma 文件 `RBAC — Foundation & Authentication` 与 `RBAC — Administration`
> 代码位置：`rbac-admin/`；设计稿截图见 `docs/images/figma/`

## 一、完成情况总览

| 手册要求 | 实现情况 | 证据 |
| --- | --- | --- |
| 登录页（默认/错误/加载） | 完成，含表单内错误提示与 Toast、按钮 loading、redirect 回跳 | `src/views/Login.vue`，`screenshots/acceptance/01-login.png` |
| 系统框架（Header/Sidebar/Content、菜单选中态） | 完成，Header 64、Sidebar 240、内容宽 1200，选中态由路由 `meta.menuKey` 驱动 | `src/layouts/AdminLayout.vue`，`docs/images/figma/layout-main.png` |
| 用户管理（分页、搜索、增删改、分配角色、无权限置灰） | 完成，四个弹窗与二次确认齐全 | `src/views/UserManagement.vue`，`screenshots/acceptance/03-users.png` |
| 角色管理（列表、权限树弹窗、回显、半选） | 完成，`el-tree` 父子联动 + 叶子回显 | `src/views/RoleManagement.vue`，`docs/images/figma/roles-tree-states.png` |
| 权限树页（3.5 明确要求） | 新增只读页 `/permissions`，渲染后端组合模式返回的树 | `src/views/PermissionTree.vue` |
| 审计日志（时间倒序、筛选、分页、详情） | 完成，四类筛选 + 统计卡 + 详情弹窗 | `src/views/AuditLog.vue` |
| API 按模块封装 | `auth / user / role / permission / audit` 五个模块，统一 `utils/request.js` | `src/api/` |
| 环境变量管理基地址 | `VITE_API_BASE_URL`，业务代码无硬编码 | `.env.example` |
| 路由守卫（登录 + 页面权限） | 完成：未登录带 `redirect` 跳登录；`meta.permission` 不满足时提示并回概览 | `src/router/index.js` |
| 按钮权限（隐藏/置灰） | 完成：按后端下发权限码置灰，viewer 用例可复现 | `screenshots/acceptance/10-permission-disabled.png` |
| 设计还原（差异 ≤10%） | 16 项关键尺寸逐项对齐，误差 ≤2px；`verify-visual.mjs` 28 项全过 | 本报告第九节 |
| 文档与架构图 | 本报告 + `ARCHITECTURE.md` + 架构图 `images/frontend-architecture.png` | 本文件 |
| 真实后端联调 | **已完成（SQLite）**：课程仓库新增 `com.rbac.web` REST 层，JWT + CORS + 实验五代理层权限校验，`verify-real.mjs` 20/20；MySQL 待环境补测 | `README.md` 第六节 |

## 二、Figma 设计稿

### 2.1 五个页面

**登录页**：左 560 品牌区（subtle 底 + 几何装饰），右 880 表单区，标题 30px、表单宽 400、Logo 56。

![登录页设计稿](images/figma/login-main.png)

**系统框架**：Header 64、Sidebar 240、内容区 padding 32、内容宽 1136（主 Frame 1440×900）。

![系统框架设计稿](images/figma/layout-main.png)

**用户管理**：搜索 + 新增按钮 + 表格（表头 40、行高 56、头像 32）+ 分页。

![用户管理设计稿](images/figma/users-main.png)

**角色管理**：角色表格 + 分配权限弹窗（宽 560，树容器独立滚动）。

![角色管理设计稿](images/figma/roles-main.png)

**审计日志**：三张统计卡 + 筛选栏 + 时间倒序表格 + 详情弹窗（宽 480）。

![审计日志设计稿](images/figma/audit-main.png)

### 2.2 状态覆盖

| 页面 | 设计状态 | 前端实现 |
| --- | --- | --- |
| 登录 | 默认 / 错误 / 加载 | 三种状态均实现，见 `login-states.png` |
| 系统框架 | 菜单默认 / hover / 选中 / 用户菜单展开 | `.is-active`、`:hover`、下拉菜单 |
| 用户 | 列表 / 新增 / 分配角色 / 删除确认 / 无权限 | 四个弹窗 + 按钮置灰 |
| 角色 | 列表 / 新增 / 分配权限 / 删除 / 半选 / 无权限 | 树节点三态：未选 / 已选 / 半选 |
| 审计 | 列表 / 详情 / 空 / 失败 / 加载 | 空态、失败态、loading、详情弹窗；审计页与详情共用 `perm:read`，能进页面即可看详情，无权限态改在用户/角色页演示 |

![登录三态](images/figma/login-states.png)

![用户无权限态](images/figma/users-disabled.png)

![权限树勾选状态](images/figma/roles-tree-states.png)

![审计详情](images/figma/audit-detail.png)

### 2.3 设计令牌

设计令牌从 Figma 读取后落到 `src/styles/variables.css`，组件只引用变量，不写死色值：

| 类别 | 值 |
| --- | --- |
| 品牌色 | `#536DFE` / hover `#4056D6` / subtle `#EEF1FF` |
| 背景 | canvas `#F8F9FB` / surface `#FFFFFF` |
| 文字 | `#171B24` / `#626A78` / `#9298A5` |
| 边框 | `#F0F1F4` |
| 状态色 | success `#269B70` / warning `#D69A36` / danger `#D95555` / info `#5288D8` |
| 间距 | 4px 网格（4/8/12/16/24/32） |
| 圆角 | 4/8/10/12 |

## 三、设计稿到组件

采用四步转化法：

1. **拆结构**：识别 Header / Sidebar / Content 三个布局容器，以及 Table、Form、Dialog 三类重复结构。
2. **提令牌**：把 Figma Style 面板里的颜色、字号、间距、圆角导出为 CSS 变量（`--rb-*` 前缀）。
3. **做映射**：Figma Button → `BaseButton`，Input → `el-input`，Table → `el-table`，Dialog → `el-dialog`，Tree → `el-tree`。
4. **补状态**：hover / active / disabled / loading / error / empty 逐一在代码里落地，并用自动化脚本验证。

| Figma 页面 | Vue 文件 | 路由 |
| --- | --- | --- |
| 01-Login | `views/Login.vue` | `/login` |
| 02-Layout | `layouts/AdminLayout.vue` + `components/layout/*` | `/` |
| 03-UserManagement | `views/UserManagement.vue` | `/users` |
| 04-RoleManagement | `views/RoleManagement.vue` | `/roles` |
| 05-AuditLog | `views/AuditLog.vue` | `/audit` |
| 权限树（3.5） | `views/PermissionTree.vue` | `/permissions` |

两个 Figma 文件之间存在大量“外观相同、仅状态不同”的副本（例如三个页面各自的 Sidebar）。前端没有照搬三份，而是实现一个 `AppSidebar`，用路由 `meta.menuKey` 决定高亮项，把重复结构收敛成一份。

## 四、前端架构

![前端架构图](images/frontend-architecture.png)

分层职责：

- **视图层 `views/`**：负责取数与交互，不直接拼 URL，不计算权限。
- **状态层 `stores/auth.js`**：保存 token / user / permissions，`can(code)` 只做 UI 判断。
- **路由层 `router/index.js`**：登录态守卫 + 页面级权限守卫 + `document.title`。
- **接口层 `api/`**：按业务拆分模块，Mock 与真实模式在 `api/mode.js` 一处切换。
- **请求层 `utils/request.js`**：统一 BaseURL、附加 Bearer Token、解包 `{success,data,message}`、分类处理 401/403/500。
- **数据源**：Mock Adapter（当前演示）或实验五后端 REST（待补 Web 层）。

组件树（节选）：

```
App.vue
├── Login.vue
└── AdminLayout.vue
    ├── AppHeader → UserMenu → UserAvatar
    ├── AppSidebar（按权限过滤菜单）
    └── router-view
        ├── UserManagement.vue → DataTable / UserAvatar / StatusBadge
        ├── RoleManagement.vue → PermissionTree（el-tree）
        ├── PermissionTree.vue（只读树）
        └── AuditLog.vue → StatusBadge / UserAvatar
```

## 五、API 封装与拦截器

`src/utils/request.js` 的核心职责：

```js
const service = axios.create({
  baseURL: import.meta.env.VITE_API_BASE_URL || '/api',
  timeout: 15000
})

service.interceptors.request.use((config) => {
  const token = getToken()
  if (token) config.headers.Authorization = `Bearer ${token}`
  return config
})

service.interceptors.response.use(
  (response) => {
    const body = response.data
    if (body.success === true) return body.data
    if (body.success === false) {
      ElMessage.error(body.message || '操作失败')
      return Promise.reject(new Error(body.message))
    }
    return body
  },
  (error) => {
    const status = error.response?.status
    if (status === 401) {
      clearAuth()
      unauthorizedHandler()   // main.js 注入：resetAuth + 跳登录页
    } else if (status === 403) {
      ElMessage.error('权限不足')
    } else if (status === 500) {
      ElMessage.error('服务器内部错误')
    }
    return Promise.reject(error)
  }
)
```

几个关键点：

- **401 必须同时清 Pinia**。只清 localStorage 时，`auth.token` 还在，路由守卫会把用户从 `/login` 再送回业务页，表现为“过期了却跳不回登录页”。现在 `main.js` 的 `onUnauthorized` 先 `useAuthStore().resetAuth()` 再跳转。
- **403 只提示，不登出**。403 是“身份有效但权限不足”，与 401 的语义不同。
- **成功响应统一解包**。页面拿到的直接是 `data`，不关心 `success` 包装。
- **Mock 与真实共用同一契约**。Mock 返回的也是解包后的数据，页面代码不需要改。

## 六、路由与权限控制

### 6.1 权限码

前端权限码与实验五后端 `PermissionCodes` / `permissions` 种子逐字一致：

| 前端常量 | 权限码 | 用途 |
| --- | --- | --- |
| `USER_READ` | `user:read` | 用户列表、页面进入 |
| `USER_ADD` | `user:add` | 新增用户 |
| `USER_UPDATE` | `user:update` | 编辑用户 |
| `USER_DELETE` | `user:delete` | 删除用户 |
| `USER_ASSIGN_ROLE` | `perm:assign` | 分配用户角色（后端归在权限管理） |
| `ROLE_READ` | `role:read` | 角色列表、页面进入 |
| `ROLE_ADD` | `role:add` | 新增角色 |
| `ROLE_UPDATE` | `role:update` | 编辑角色 |
| `ROLE_DELETE` | `role:delete` | 删除角色 |
| `ROLE_ASSIGN_PERMISSION` | `role:assign` | 分配角色权限 |
| `PERM_READ` | `perm:read` | 权限树页 |
| `AUDIT_READ` | `perm:read`（暂借） | 审计页与详情 |

说明：后端 `permissions` 表目前没有审计权限码，审计页暂用 `perm:read`，在 `utils/permission.js` 一处集中声明；后端补 `audit:read` 后只改这一行。

### 6.2 守卫

```js
router.beforeEach((to) => {
  const auth = useAuthStore()

  if (to.path === '/login' && auth.isLoggedIn) {
    return { path: firstAccessiblePath(auth.permissions) }
  }
  if (to.meta.public) return true
  if (!auth.isLoggedIn) {
    auth.resetAuth()
    return { path: '/login', query: { redirect: to.fullPath } }
  }
  if (to.meta.permission && !auth.can(to.meta.permission)) {
    ElMessage.warning('无权限访问该页面')
    return { path: '/overview' }
  }
  return true
})
```

路由 `meta.permission` 分别绑定 `user:read`、`role:read`、`perm:read`、`perm:read`（审计）。侧边栏与概览入口使用同一套权限码过滤，避免“菜单能点、进去被弹回”。

边界：前端守卫只负责 UI 与导航，**不做授权决策**。真正的越权拦截在实验五后端代理层（`@RequiresPermission` + JDK 动态代理），返回 403 并写 `SECURITY_AUDIT`。

## 七、页面实现要点

- **登录**：表单校验、按钮 loading 防重复提交、错误态表单内提示 + Toast、登录成功按 `redirect` 或第一个有权限的页面落地。
- **用户管理**：分页搜索、新增/编辑弹窗、角色多选分配、删除二次确认；无权限时按钮 `disabled` 并保留可见（符合设计稿）。
- **角色管理**：角色 CRUD、权限树弹窗。回显时只把叶子 id 传给 `setCheckedKeys`，父节点状态交给 `el-tree` 推导，半选态才不会丢失。
- **权限树页**：只读渲染后端树，`props` 映射 `permName` / `children`，顶部显示节点、分组、叶子三类计数。
- **审计日志**：操作人/类型/结果/时间范围四类筛选、时间倒序、分页、详情弹窗、空态与失败态。

## 八、Mock 与真实联调

### 8.1 两种模式

`VITE_USE_MOCK=true`（默认）时，`src/api/mock/adapter.js` 接管全部请求，模拟 120~320ms 延迟，五个页面可脱离后端独立演示。三个 Mock 账号：

| 账号 | 密码 | 权限 |
| --- | --- | --- |
| `admin` | `admin123` | 全部权限 |
| `viewer` | `viewer123` | `user:read` / `role:read` / `perm:read`，用于按钮置灰 |
| `auditor` | `auditor123` | 仅 `perm:read`，用于验证路由守卫 |

`VITE_USE_MOCK=false` 时，请求经 Vite 代理转到课程仓库的 REST 服务（默认 `http://127.0.0.1:8080`）。真实账号来自 SQLite 种子：

| 账号 | 密码 | 权限 |
| --- | --- | --- |
| `admin` | `password` | 全部 15 条权限 |
| `alice` | `password` | `user:read/update`、`role:read`、`perm:read` |
| `bob` | `password` | 已禁用，登录会被拒绝 |

### 8.2 后端实现

后端没有引入 Spring，用 JDK 自带 `HttpServer` + Gson 实现，包在课程仓库 `src/main/java/com/rbac/web/`：

| 类 | 职责 |
| --- | --- |
| `WebServerMain` | 启动入口：读族名、重建表与种子、启动 8080 |
| `ApiServer` | 路由、CORS、Bearer 解析、错误分类、接口实现 |
| `TokenService` | HS256 JWT 的签发与校验（8 小时过期） |
| `Dtos` / `DtoMapper` | 实体到接口 DTO 的映射（不含口令字段） |

复用的既有成果：

- 权限校验不是重写的：`PermissionCheckSupport` + 静态代理 `UserPermissionCheckProxy` / `RolePermissionCheckProxy`，越权直接 403；
- 登录、授权、安全校验的事件由实验四的 `BusinessEventSubject` 发布，`AuditLogListener` 写 `audit_log`；
- 数据库访问仍走实验一的 DAO 工厂与连接池，没有新增数据访问路径。

为对齐前端，后端补了三处原本缺的契约：

1. `roles` 表新增 `role_code`（两族 schema、种子、模型、DAO 同步），界面上的“角色标识”不再是前端虚构字段；
2. `UserService` 新增 `deleteUser`（含 `user:delete` 权限映射与静态代理），前端删除用户有真实入口；
3. `AuditLogDao` 新增 `findById`，审计详情不再靠“最近 N 条里翻”。

审计接口只返回 `audit_log` 的六列（`id`、`eventType`、`eventTime`、`operatorId`、`operatorName`、`details`）。界面需要的“对象、结果、失败原因”由前端从 `details` 的 `k=v` 文本派生，后端没有为了展示加列。

### 8.3 启动与验证

```bash
# 课程仓库根目录
mvn clean package
run.bat api sqlite        # 或 ./run.sh api sqlite
# 输出：RBAC API 已启动：http://127.0.0.1:8080/api

# 前端目录
VITE_USE_MOCK=false npm run dev -- --port 5178
```

真实联调验收脚本：

```bash
node scripts/verify-real.mjs
```

20 项断言全部通过，覆盖：管理员登录与菜单、用户新增/删除、角色列表与 15 节点权限树、审计筛选与详情、alice 的按钮禁用、无角色 guest 的菜单过滤与路由守卫、坏 token 的 401 回登录。

需要注意：服务启动时会重建表和种子数据（加 `--keep` 可保留），JWT 密钥是开发用默认值（部署时用 `-Drbac.jwt.secret` 覆盖），MySQL 侧尚未实跑。

## 九、测试与验收

### 9.1 构建

```bash
npm run build
```

构建通过。`dist/assets` 按路由拆分：Login 3.1KB、UserManagement 9.7KB、RoleManagement 9.7KB、AuditLog 8.9KB、PermissionTree 2.4KB。

### 9.2 功能验收（`verify-full.mjs`）

44 项断言全部通过（100%），覆盖：

- 登录页标题、品牌区宽、错误态、成功跳转；
- Header / Sidebar / 内容区尺寸、菜单选中态、用户菜单；
- 用户列表、搜索、新增弹窗、分配角色、删除确认、按钮禁用；
- 角色列表、权限弹窗宽、树节点数、勾选与半选、默认展开；
- 审计统计卡、时间倒序、筛选与重置、详情字段；
- viewer 的新增/编辑禁用与详情可用；
- auditor 落地审计页、菜单过滤、`/users` 被挡回 `/overview`、权限树 15 节点；
- 未登录跳转与 `redirect` 保留。

### 9.3 视觉验收（`verify-visual.mjs`）

28 项全部通过，关键尺寸：

| 元素 | 设计稿 | 实测 |
| --- | --- | --- |
| 登录品牌区 | 560×900 | 560×900 |
| 登录表单宽 | 400 | 400 |
| Header 高 | 64 | 64 |
| Sidebar 宽 | 240 | 240 |
| MainArea 宽 | 1200 | 1200 |
| 表头 / 行高 | 40 / 56 | 40 / 56 |
| 用户/权限/详情弹窗宽 | 480 / 560 / 480 | 480 / 560 / 480 |

### 9.4 真实联调验收（`verify-real.mjs`）

20 项断言全部通过（100%）：管理员登录、用户新增/删除、角色列表、权限树 15 节点、审计筛选与详情、alice 按钮禁用、guest 菜单过滤与路由守卫、401 回登录。

### 9.5 验收截图

`screenshots/acceptance/` 下有 12 张实际运行截图：登录、登录错误、用户、用户新增、角色、分配权限、审计、审计详情、用户菜单、无权限按钮、权限树页、路由守卫拦截（auditor 访问 `/users` 被挡回概览并提示）。

## 十、问题与解决

| # | 问题 | 定位 | 解决 |
| --- | --- | --- | --- |
| 1 | 头像不渲染 | DOM 计数为 0，组件被 `v-if="visible"` 挡住 | 移除未定义变量 |
| 2 | 权限树只显示一层 | `default-expanded-keys` 依赖了错误的 computed | 改为 `default-expand-all` |
| 3 | 权限树没有半选 | 回显时把父节点 id 一起传给 `setCheckedKeys` | 只回显叶子 id，父节点由 el-tree 推导 |
| 4 | 登录页 DOM 有“占位”文本 | 错误提示用 `errorMessage &#124;&#124; '占位'` 撑高度 | 改为空字符串 + `min-height` |
| 5 | Mock 与拦截器语义不一致 | 登录后 token 丢失 | Mock 直接返回解包后的 data |
| 6 | 登录表单垂直居中（应顶部对齐） | 截图测量 | 改 flex 布局 + `padding-top: 88` |
| 7 | 登录页脚未贴底 | 截图对比 | 拆分 form-area 与 footer |
| 8 | 分页翻页按钮无描边 | computed style 检查 | 统一 1px 描边 + 32×32 |
| 9 | 权限树弹窗底部裁切 | 截图复查 | 树容器独立滚动 + 弹窗 `top: 6vh` |
| 10 | Dev server 因 EBUSY 崩溃 | 进程退出码 | Vite watch 忽略临时目录 |
| 11 | 401 后跳不回登录页 | 只清 localStorage，Pinia token 仍在，守卫又送回业务页 | `onUnauthorized` 先 `resetAuth()` |
| 12 | 路由无页面级权限 | 直接输入 URL 可进无权限页 | 路由 `meta.permission` + 守卫 + 菜单过滤 |
| 13 | 权限码与后端不一致 | 前端 `user:view/create/edit`，后端 `user:read/add/update` | 统一为后端码，Mock 与文档同步 |
| 14 | 视觉脚本一项断言过期 | viewer 有审计权限，却期望详情禁用 | 改为“详情可用”，脚本失败时返回非零退出码 |
| 15 | 状态枚举不一致 | 前端 `ACTIVE`，后端 `ENABLED` | 前端统一为 `ENABLED`，Mock 同步 |
| 16 | 后端没有角色标识 | `roles` 表没有 `role_code`，界面这一列是虚构的 | 两族 schema、种子、模型、DAO 增加 `role_code` |
| 17 | 审计字段不匹配 | 后端只有 6 列，前端按 13 个展示字段设计 | 后端返回 6 列，前端从 `details` 派生对象/结果/原因 |
| 18 | 后端没有删除用户 | `UserService` 只有禁用 | 增加 `deleteUser` + `user:delete` 映射 + 静态代理 |
| 19 | 权限树没有 id | `PermissionComponent` 只有 code/name/children | HTTP 层按 permissions 表组装带 id 的树 DTO |

## 十一、不足与加分项

不足：

1. 真实联调只在 SQLite 上跑过，MySQL 待有环境补测；后端启动时会重建种子数据，不适合保存长期数据；
2. 审计权限码暂借 `perm:read`，语义不精确；JWT 密钥是开发默认值，部署时需覆盖；
3. 无移动端适配（未加断点），当前按 1440 桌面设计还原；
4. 前端单元测试尚未接入（只有基于 Edge 的端到端验收脚本）。

可选加分项（本次未做）：

- TypeScript 重构（+3）；
- 自定义指令 `v-permission`（+2），可把模板里重复的 `auth.can` 收口；
- 审计日志实时刷新（+3），可用轮询或 SSE；
- Vitest + Vue Test Utils 单元测试（+2）。

## 附：文档索引

- `README.md`：技术栈、目录、账号、API 契约、运行方式
- `docs/ARCHITECTURE.md`：分层、组件树、状态、请求链路、守卫链路
- `docs/FIGMA-VUE-MAPPING.md`：Figma 页面/组件与 Vue 文件的映射
- `docs/API-INTEGRATION.md`：设计转化、API 封装、守卫、权限边界、联调步骤
- `docs/ACCEPTANCE.md`：评分项自检与缺陷记录
- `docs/REPORT.md`：本报告
