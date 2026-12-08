# 实验六 自检验收报告

> 按实验六评分标准逐项自检。所有结论均来自实际运行与自动化测试，非计划性描述。

## 一、评分项自检

### 1. Figma 设计稿（15 分）

| 要求 | 完成情况 |
|---|---|
| 五个页面设计完成 | ✅ Login / System Layout / User Management / Role Management / Audit Log 均已在 Figma 完成，截图已导出到 `docs/images/figma/` |
| 原生可编辑图层 | ✅ 全部为 Frame/Text/Component/Instance/Auto Layout |
| 组件化与变量 | ✅ 8 个基础组件 + 业务组件；RBAC Tokens 变量集合（23 项） |
| 状态展示 | ✅ 登录 3 态、用户 7 态、角色 8 态、审计 8 态 |

**说明**：Figma 变量为文件级，业务页面文件与设计系统文件无法共享变量绑定；该限制已在设计阶段如实记录，未声称已绑定。

### 2. 视觉还原（20 分）

程序化测量结果（`scripts/verify-visual.mjs`）：

| 元素 | 设计稿 | 实测 | 结果 |
|---|---|---|---|
| 登录品牌区 | 560×900 | 560×900 | ✅ |
| 登录表单宽 | 400 | 400 | ✅ |
| 登录标题字号 | 30px | 30px | ✅ |
| 品牌 Logo | 56×56 | 56×56 | ✅ |
| Header 高 | 64 | 64 | ✅ |
| Sidebar 宽 | 240 | 240 | ✅ |
| MainArea 宽 | 1200 | 1200 | ✅ |
| 菜单项高 | 40 | 40 | ✅ |
| 页面标题字号 | 24px | 24px | ✅ |
| 工具栏高 | 56 | 56 | ✅ |
| 表头高 | 40 | 40 | ✅ |
| 表格行高 | 56 | 56 | ✅ |
| 头像尺寸 | 32 | 32 | ✅ |
| 用户弹窗宽 | 480 | 480 | ✅ |
| 权限弹窗宽 | 560 | 560 | ✅ |
| 审计详情弹窗宽 | 480 | 480 | ✅ |

**差异率评估**：两层证据。

1. 尺寸层：关键尺寸 16 项全部精确匹配（容差 ≤2px），颜色全部来自同一套 Token；
2. 像素层：`scripts/verify-diff.mjs` 把设计稿与 1440×900 截图叠图逐像素比对（Δ>96 记结构差异），五个页面整页结构差异 **2.69%~4.48%**，低于 10% 阈值。

| 页面 | 结构差异 | 宽松差异 |
|---|---|---|
| 登录 | 3.68% | 4.43% |
| 用户管理 | 3.83% | 5.15% |
| 角色管理 | 2.69% | 3.96% |
| 审计日志 | 4.48% | 6.38% |
| 系统框架（外壳） | 3.26% | 4.45% |

残留差异集中在表格样例数据（设计稿 28 条 / Mock 8 条）、分页文案、审计统计卡数值，以及设计稿“操作区（预留）”占位在实现里换成了真实按钮。差异图见 `screenshots/visual-diff/`。

### 3. 前端功能（25 分）

`scripts/verify-full.mjs` 共 46 项断言，**46 项全部通过（100%）**：

| 模块 | 覆盖项 |
|---|---|
| 登录页 | 标题、品牌区宽、错误态提示、登录跳转 |
| 系统框架 | Header 高、Sidebar 宽、MainArea 宽、菜单选中态、用户菜单展开与条目数 |
| 用户管理 | 头像渲染与尺寸、表头高、行高、搜索过滤、新增弹窗、表单字段、分配角色多选、删除确认文案 |
| 角色管理 | 菜单选中、列表条数、权限弹窗宽、权限树节点数、Checkbox 数、勾选状态、半选状态、默认展开 |
| 审计日志 | 菜单选中、统计卡数、时间倒序、筛选生效、重置恢复、详情字段数 |
| 权限控制 | viewer 新增禁用、行操作禁用、新增角色禁用、审计详情可用 |
| 路由守卫 | 未登录跳登录页、redirect 保留；auditor 无权限页面被挡回概览、菜单只剩 2 项、权限树 17 节点且含审计分支 |

### 4. API 对接（15 分）

| 要求 | 完成情况 |
|---|---|
| API 模块拆分 | ✅ auth / user / role / permission / audit 五个模块 |
| 统一 request 封装 | ✅ `utils/request.js` |
| BaseURL 来自环境变量 | ✅ `VITE_API_BASE_URL`，无硬编码 |
| JWT 自动附加 | ✅ `Authorization: Bearer <token>` |
| 响应拦截器统一处理 | ✅ success=false / 401 / 403 / 500 / 网络异常 |
| Mock 与真实分离 | ✅ `VITE_USE_MOCK` 单开关 |
| 字段 camelCase | ✅ |
| 分页 page/size | ✅ |
| 响应结构 success/data/message | ✅ |

**真实联调状态**：✅ **SQLite 已联调**。课程仓库新增 `com.rbac.web`（HttpServer + Gson + JWT + CORS），复用实验三服务、实验四审计监听器与实验五代理层；`scripts/verify-real.mjs` 47/47 通过（含 403 越权、完整 CRUD、审计落库、权限缓存立即生效）。MySQL 保留为书面边界：本机无可用口令，`schema-mysql.sql` 只做静态对照。

### 5. 权限控制（10 分）

| 要求 | 完成情况 |
|---|---|
| 仅使用后端权限码 | ✅ 前端只消费 `permissions: string[]`，码值与实验五 PermissionCodes 一致 |
| 不做授权决策 | ✅ 不通过角色推导权限，不在前端计算权限树继承 |
| 按钮权限控制 | ✅ 新增/编辑/删除/分配等按权限码置灰 |
| 页面访问控制 | ✅ 路由 `meta.permission` + 守卫 + 侧边栏/概览按权限过滤 |
| 安全校验在后端 | ✅ 依赖实验五代理层 `@RequiresPermission` |

### 6. 文档与说明（15 分）

| 交付物 | 路径 |
|---|---|
| 项目说明 | `README.md` |
| Figma → Vue 映射表 | `docs/FIGMA-VUE-MAPPING.md` |
| 前端架构图 | `docs/ARCHITECTURE.md` |
| API 对接说明（≥800 字） | `docs/API-INTEGRATION.md`（约 2400 汉字） |
| Mock 数据说明 | `README.md` 第六节 |
| `.env.example` | 根目录 |
| 验收报告（本文件） | `docs/ACCEPTANCE.md` |
| 实验报告（含设计稿与架构图） | `docs/REPORT.md` |
| 验收截图（12 张） | `screenshots/acceptance/` |
| Figma 设计稿截图（22 张） | `docs/images/figma/` |

## 二、状态覆盖清单

| 状态 | 是否实现 | 验证方式 |
|---|---|---|
| hover | ✅ | CSS `:hover`，按钮/菜单/行操作 |
| active | ✅ | Sidebar `.is-active`、当前页码 |
| disabled | ✅ | viewer 账号，按钮 `disabled` + muted 色 |
| loading | ✅ | 登录按钮 spinner、表格 `v-loading` |
| error | ✅ | 登录错误提示 + 输入框红色描边 |

## 三、运行与测试记录

```
环境: Windows / Node v22.23.4 / npm 10.9.9 / Edge（Chromium）
启动: npm run dev → http://127.0.0.1:5178   (ready in 348ms)
构建:    npm run build                        → 通过
视觉验收: node scripts/verify-visual.mjs     → 28/28 通过
功能验收: node scripts/verify-full.mjs       → 46/46 通过 (100%)
真实联调: node scripts/verify-real.mjs       → 47/47 通过 (SQLite)
视觉差异: node scripts/verify-diff.mjs       → 结构差异 2.69%~4.48%
过期分支: TOKEN_TTL=3 node scripts/verify-token.mjs → 4/4 通过
截图:    node scripts/capture-screenshots.mjs → 12 张
```

## 四、发现并修复的缺陷（真实记录）

| # | 缺陷 | 发现方式 | 修复 |
|---|---|---|---|
| 1 | 头像完全不渲染 | DOM 检查 avatarCount=0 | 移除误写的 `v-if="visible"` |
| 2 | 权限树只渲染 4 个节点 | 节点计数 | 改为 `default-expand-all` |
| 3 | 权限树无半选状态 | Indeterminate 计数为 0 | 回显只传叶子节点 id |
| 4 | 登录页 DOM 含「占位」文本 | DOM 文本检查 | 改为空字符串 + min-height |
| 5 | Mock 与拦截器语义不一致导致 token 丢失 | 登录后 localStorage 为空 | Mock 直接返回 data / reject |
| 6 | 登录表单垂直居中（应顶部对齐） | 截图 + offset 测量 | 改 flex 布局 + padding-top 88 |
| 7 | 登录页脚未贴底 | 截图对比 | 拆分 form-area 与 footer |
| 8 | 分页前后翻页按钮无描边 | computed style 检查 | 统一 1px 描边 + 32×32 |
| 9 | 权限树弹窗底部裁切 | 截图复查 | 树容器独立滚动 + 弹窗 top 6vh |
| 10 | Dev server 因 EBUSY 崩溃 | 进程退出码 | vite watch 忽略临时目录 |
| 11 | 401 后跳不回登录页 | 只清 localStorage，Pinia token 仍在，守卫又送回业务页 | `onUnauthorized` 先 `resetAuth()` 再跳转 |
| 12 | 路由无页面级权限，URL 可直达 | 路由没有 `meta.permission`，守卫只判登录 | 加 `meta.permission`，守卫提示并回概览，菜单同步过滤 |
| 13 | 权限码与后端不一致 | 前端 `user:view/create/edit`，后端 `user:read/add/update` | 统一为后端码，Mock 与文档同步 |
| 14 | 视觉脚本一项断言过期、失败仍退出 0 | viewer 有审计权限却期望详情禁用 | 改为“详情可用”，失败时置非零退出码 |
| 15 | 审计权限与权限树共用 `perm:read` | 手册第 2 页要求 `audit:view`，后端无审计节点 | 后端加 17 号节点 `audit:read`，前端加页面级别名映射 |
| 16 | 顶栏布局与设计稿不一致 | 像素比对顶栏差异 9.20% | 改为居中分组、品牌方块 56×56，差异降至 3.25% |
| 17 | 真实联调缺 403 / CRUD / 审计落库断言 | 只测了 UI 置灰 | verify-real 扩到 47 项，含直连 403、完整 CRUD、审计命中、缓存立即生效 |

## 五、遗留问题

1. **MySQL 未实跑**：真实联调只在 SQLite 上完成，MySQL 两族同构，待环境补测；后端启动会重建种子数据；
2. **审计查询仍扫内存**：`audit:read` 已独立，但审计列表在内存里扫最近 1000 条再分页，数据量大了应改 SQL 分页；
3. **Figma 对比度技术债**：设计系统中表头 muted（2.89:1）与白字配主色（4.21:1）未达 WCAG AA，属 Token 层问题，前端严格还原设计未擅自修改；
4. **个人资料**菜单项为预留入口，无独立页面（实验未要求）；
5. 像素差异率由脚本计算，阈值与算法写在 `scripts/verify-diff.mjs` 顶部，可复跑复核；
6. **删用户是硬删除**：`audit_log.operator_id` 无外键，删除不会报外键错，但会留下悬空 id；`operator_name` 已冗余在审计行里，展示不受影响——已确认的设计边界。

## 六、结论

- 前端工程：**可安装、可启动、可交互**，五个业务页 + 权限树页完整；
- 自动化验收：**46/46（100%）**，视觉 **28/28**，视觉差异 **≤4.48%**；
- 视觉尺寸：**16 项关键规格全部精确匹配**；
- 页面权限：**路由守卫 + 菜单过滤 + 按钮置灰**均已实现；
- 真实联调：**SQLite 已完成，47/47 通过**（含 403 越权、完整 CRUD、审计落库、权限缓存）；MySQL 保留为书面边界。
