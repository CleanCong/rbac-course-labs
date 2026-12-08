# 前端对接说明

> 实验六要求：覆盖设计转化、API 封装、路由守卫、联调过程、问题与解决方案，不少于 800 字。

## 一、设计转化：从 Figma 到可运行组件

本项目的视觉依据不是参考图，而是通过 Figma Bridge 逐帧读取到的真实图层数据。设计文件分为两个：`RBAC — Foundation & Authentication`（包含 Design System、Login、System Layout）与 `RBAC — Administration`（包含三个业务页面）。这里遇到的第一个问题就与 Figma 的文件模型有关。

**问题一：变量与组件是文件级的，跨文件无法直接复用。** 最初的任务书假设可以把设计系统文件中的 `RBAC Tokens` 变量直接引用到业务页面文件，但实际读取后发现：Figma 变量集合属于所属文件，业务文件内变量列表为空；组件实例同样无法跨文件引用。此外，当前运行环境的插件沙箱对 `figma.variables` 只开放只读能力，连在本文件内新建变量集合也会失败（`createVariableCollection` 不可用，`createVariable` 因集合代理对象被剥离而报参数校验错误）。

**解决方案**：放弃跨文件绑定，改为「读取值 → 落成 CSS 变量 → 全局引用」的迁移路径。具体做法是把读取到的 23 个 Token（13 个颜色 + 6 个间距 + 4 个圆角）全部写入 `src/styles/variables.css`，命名采用 `--rb-*` 前缀；组件样式一律引用变量，禁止硬编码色值。这样虽然失去 Figma 变量改动能自动同步的能力，但保证了前端只有一处视觉来源，改主题只需改一个文件。

**问题二：外观相同但来源不同的组件需要统一。** 两个 Figma 文件里存在大量外观相同但彼此独立的组件副本（例如三个页面各自的 Sidebar 只是因为 Active 菜单不同而拆分成了独立组件）。如果照搬，前端会出现三套几乎一样的 Header 与 Sidebar 代码。解决方案是识别「结构相同、仅状态不同」这一点，在 Vue 中实现为一个组件 + 状态驱动：`AppSidebar` 通过路由 `meta.menuKey` 决定哪一项高亮，`AdminLayout` 作为唯一布局容器被三个业务页共用，从而把三份重复结构收敛成一份。

**问题三：Element Plus 默认视觉与设计稿冲突。** 设计稿的输入框高 42、圆角 8、边框 `#F0F1F4`，按钮高 44、主色 `#536DFE`，表格行高 56、表头 11px 且为 canvas 底色；而 Element Plus 默认是 32 高、4px 圆角、另一套主色。若在每个页面写 `:deep()` 覆盖，会产生大量重复且容易遗漏。解决方案是在 `global.css` 中集中覆盖 Element Plus 的 CSS 变量与关键类（输入框、按钮、表格、分页、弹窗、树、复选框），组件内只保留自身布局。集中覆盖的好处是改一处全局生效，也便于后续主题切换。

## 二、API 封装：契约先行与 Mock 分离

后端一开始是纯 Java 服务层库，包含 DAO 抽象工厂、业务 Service、组合模式权限树、观察者审计链与代理层鉴权，但没有 Web 层。因此前端先按任务书定义契约并用 Mock 跑通五个页面；随后在课程仓库补了 `com.rbac.web`（JDK HttpServer + Gson + JWT + CORS），真实联调已在 SQLite 上完成，见第六节。

在这种情况下，我采取「契约先行 + Mock 严格对齐」的策略：

1. **先定义契约**：按任务书要求统一响应体为 `{ success, data, message }`，分页参数为 `page`（从 1 开始）与 `size`，字段全部 camelCase。用户、角色、权限、审计四个 VO 的字段对照后端 `model` 包设计，并明确了几处适配：状态统一为 `ENABLED/DISABLED`，角色补 `roleCode`，审计只传六列、展示字段由前端从 `details` 派生。
2. **再实现 Mock**：`src/api/mock/database.js` 存放种子数据（8 个用户、4 个角色、15 个权限节点组成三层树、8 条审计日志），`adapter.js` 实现与真实接口一一对应的函数，并加入 120~320ms 随机延迟，目的是让 loading 状态是真实可见的而不是瞬间跳过。
3. **模式开关隔离**：`src/api/mode.js` 的 `isMock()` 读取 `VITE_USE_MOCK`，每个 API 函数内部只做一次判断（`if (isMock()) return mockXxx() else return request.xxx()`）。业务组件完全不知道数据来源，切换模式不需要改任何页面代码。

这里踩过一个值得记录的坑：Mock 最初返回的是完整信封 `{ success: true, data: {...} }`，而真实模式下 axios 响应拦截器会在 `success === true` 时**解包**直接返回 `body.data`。两者行为不一致导致登录后 token 被读成 `undefined`，表现是「提示登录成功但页面停在登录页、localStorage 无 token」。修复方式是让 Mock 的成功分支也直接返回 `data`、失败分支直接 `reject` 一个带 `isBusinessError` 标记的 Error，从而与拦截器语义完全对齐。这个问题的教训是：Mock 层必须模拟**封装后的行为**，而不是模拟原始 HTTP 报文。

## 三、拦截器与路由守卫

`src/utils/request.js` 承担三件事。第一是基地址统一，只从 `VITE_API_BASE_URL` 读取，业务代码里不出现任何后端地址。第二是请求拦截器自动附加 JWT，格式为 `Authorization: Bearer <token>`，token 从 localStorage 读取。第三是响应拦截器做错误分类：`success === false` 视为业务失败并弹出后端 `message`；HTTP 401 清除认证状态、提示「登录已过期」并跳转登录页；403 提示权限不足；500/502/503 提示服务器错误；无响应则提示网络异常。为了不让 `request.js` 依赖 router 形成循环引用，401 的跳转逻辑通过 `onUnauthorized(handler)` 在 `main.js` 中注入。这里有一个容易漏掉的点：401 不能只清 localStorage，还要清 Pinia 里的 token，否则路由守卫看到 `isLoggedIn` 仍为 true，会把用户从 `/login` 再送回业务页，表现为“过期了但跳不回登录页”。现在 `main.js` 的处理是先 `useAuthStore().resetAuth()` 再 `router.replace('/login')`。

路由守卫在 `router/index.js`。规则有五条：登录页允许匿名访问；已登录用户访问登录页时回到第一个有权限的页面（`firstAccessiblePath`）；未登录访问受保护页面时先 `resetAuth()` 清理可能残留的失效状态，再跳转 `/login` 并携带 `redirect` 参数；每条业务路由声明 `meta.permission`，权限码不满足时提示「无权限访问该页面」并回到 `/overview`；登录成功后由 `Login.vue` 读取 `route.query.redirect` 回到原目标页。`afterEach` 负责设置 `document.title`。侧边栏与概览入口用同一套权限码过滤，避免“菜单能点、进去被弹回”。

## 四、权限控制的边界

项目严格区分「UI 层面的显隐/禁用」与「真正的授权」。前端只消费后端登录响应里的 `permissions: string[]`，通过 `auth.can('user:add')` 这类调用控制按钮的 `disabled`，**不通过角色名推导权限，也不在前端计算权限继承关系**。权限树的父子联动勾选只是界面表现，真正的继承计算（向下展开整棵子树、拒绝优先做差集、向上补菜单路径）由后端实验二的组合模式完成。测试时用三个账号验证了这条边界：`admin` 全部权限、按钮全可用；`viewer` 仅 `user:read` / `role:read` / `perm:read` 三条只读权限，新增按钮与行内编辑/删除按钮全部置灰但仍然可见（而不是隐藏），符合设计稿对无权限状态的要求；`auditor` 只有 `perm:read`，登录后落在审计页，直接访问 `/users` 会被守卫挡回 `/overview`，侧边栏也不显示用户/角色菜单。

权限码与实验五后端 `PermissionCodes` 逐字一致（`user:read/add/update/delete`、`role:read/add/update/delete/assign`、`perm:read/assign`、`audit:read`）。审计不再借用 `perm:read`：后端 `permissions` 表新增 16「审计管理」与 17「查看审计日志」，权限树从 15 节点变为 17 节点，“能看权限树”与“能看操作记录”是两条独立授权。

任务书第 2 页与我用的词表不完全一样（手册写 `user:view` / `role:view` / `permission:view` / `audit:view`），两种都留：路由 `meta.permission` 用手册词表，按钮用后端词表，`utils/permission.js` 的 `PAGE_ALIASES` 负责映射，`hasPermission` 同时认两边。

## 五、联调过程与验证方法

验证以浏览器自动化为准（人工点按无法复跑）。用本机 Microsoft Edge + `playwright-core` 写了四套脚本，前两套跑 Mock，后两套跑真实服务：

- `scripts/verify-visual.mjs`：测量关键元素的实际渲染尺寸与设计稿规格的偏差（品牌区 560、Header 64、Sidebar 240、MainArea 1200、表头 40、行高 56、头像 32、弹窗 480/560 等）。
- `scripts/verify-full.mjs`：覆盖五个页面与全部交互，共 46 项断言，包括登录成功/失败、搜索过滤、四个用户弹窗、权限树三种勾选状态与展开、审计时间倒序、筛选与重置、详情字段数、viewer 账号的按钮禁用、auditor 的菜单过滤（只剩 2 项）与页面守卫、权限树页 17 个节点且含审计分支、未登录跳转与 redirect 保留。

首轮运行结果是 31/35，暴露了四个真实缺陷，都不是「看起来没问题」就能发现的：

1. **头像完全不渲染**：`UserAvatar.vue` 里误写了一个未定义的 `v-if="visible"`，导致组件渲染为注释节点。DOM 检查发现 `.user-avatar` 计数为 0，而页面上只是「缺了头像」很容易被忽略。
2. **权限树只显示一层**：`el-tree` 需要显式展开，原实现只传了 `default-expanded-keys` 且依赖一个未正确计算的 computed，实际只渲染出 4 个节点。改为 `default-expand-all` 后节点数变为 17，层级完整可见。
3. **权限树没有半选状态**：回显时把父节点 id 一起传给了 `setCheckedKeys`，在 `check-strictly: false` 的情况下父节点被强制全选，Indeterminate 永远不出现。修复为先从树中收集叶子节点、只回显「实际被授权的叶子」，父节点状态交给 `el-tree` 自动推导。
4. **登录页出现「占位」字样**：错误提示为了保持高度用了 `{{ errorMessage || '占位' }}`，虽然 `opacity: 0` 看不见，但 DOM 里确实有这段文本，属于不该有的脏数据。改为空字符串并保留 `min-height`。

修复后重跑达到 46/46，视觉验收 28/28，真实联调 47/47，过期分支 4/4；脚本失败时都会返回非零退出码。另外通过截图复核发现并修正了三处视觉问题：登录页表单应顶部对齐（padding-top 88）而非垂直居中、页脚应贴底（设计稿 y≈821）、分页的前后翻页按钮缺少与其他页码一致的 1px 描边。权限树弹窗最初还有底部裁切，原因是弹窗默认高度不足且树的 `max-height` 与容器冲突，通过给树容器设定独立滚动区并调整弹窗 `top` 解决。

## 六、真实联调（SQLite 已完成）

后端没有引入 Spring，用 JDK 自带 `HttpServer` + Gson 实现，放在课程仓库 `src/main/java/com/rbac/web/`。它复用实验三的服务、实验四的审计监听器与实验五的权限代理，不重复实现业务或 RBAC。

启动：

```bash
# 课程仓库根目录
mvn clean package
run.bat api sqlite        # 或 ./run.sh api sqlite
# RBAC API 已启动：http://127.0.0.1:8080/api
```

前端切真实模式：

```bash
VITE_USE_MOCK=false npm run dev -- --port 5178
```

真实账号来自种子：`admin / password`（全部权限）、`alice / password`（只读 + 改用户）、`bob / password`（禁用）。

### 6.1 为对齐前端补的契约

| 问题 | 处理 |
| --- | --- |
| 前端 `ACTIVE`，后端 `ENABLED` | 前端统一为 `ENABLED`，Mock 同步 |
| 后端 `roles` 没有 `role_code` | 两族 schema、种子、模型、DAO 增加 `role_code` |
| 后端 `UserService` 没有删除 | 增加 `deleteUser`，映射 `user:delete`，同步静态代理 |
| 审计只有 6 列 | 后端返回 6 列，前端从 `details` 的 `k=v` 派生对象/结果/失败原因 |
| 权限树没有 id | HTTP 层按 `permissions` 表组装带 id 的树 DTO，供 `el-tree` 使用 |

### 6.2 认证与权限

- 登录签发 HS256 JWT，8 小时过期；请求头 `Authorization: Bearer <token>`；
- 请求进入时解析 token 并写入 `OperatorContext`，响应结束 `clear`；
- 业务接口全部经过实验五的静态代理，越权返回 403；审计列表/统计/详情统一校验 `audit:read`；
- CORS 允许 `*` 与 `Authorization` 头，OPTIONS 预检返回 204。

### 6.3 验证

```bash
node scripts/verify-real.mjs
```

47 项断言全部通过，覆盖六组：登录与菜单、权限隔离（只授 OPERATOR 的账号读权限树 200、读审计 403）、用户 CRUD（新增/修改/分配角色/删除）、角色 CRUD（新增/修改/分配权限回读/被引用时删除 400/解除引用后可删）、审计落库（按 `eventType` + `operator` 过滤，数量增加且能按 `roleId` 命中）、权限缓存（授权后同一 token 立即 200，收回后立即 403）与认证边界（缺 token / 畸形 / 篡改签名 401）。

过期分支不在这个脚本里：它要等时间，单独用 `scripts/verify-token.mjs`，服务端以 `-Drbac.jwt.ttl=3` 启动，跑出 4/4。

剩余：

1. MySQL 未实跑，两族 SQL 同构，待有环境补测；
2. 服务启动会重建表与种子（`--keep` 可保留），JWT 密钥是开发默认值（`-Drbac.jwt.secret` 可覆盖）；
3. 审计查询在内存里扫最近 1000 条，数据量大了应改成 SQL 分页。
