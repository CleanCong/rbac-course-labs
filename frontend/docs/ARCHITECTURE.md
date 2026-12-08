# 前端架构说明

## 一、整体分层

```
┌─────────────────────────────────────────────────────────────┐
│                        浏览器 / 用户                          │
└─────────────────────────────────────────────────────────────┘
                              │
┌─────────────────────────────▼───────────────────────────────┐
│  Views（页面层）                                             │
│  Login / UserManagement / RoleManagement / AuditLog /        │
│  Overview                                                    │
│  · 只做编排与交互，不直接出现 axios 与 URL                    │
└─────────────────────────────┬───────────────────────────────┘
                              │ 调用
┌─────────────────────────────▼───────────────────────────────┐
│  API 模块层（src/api/*.js）                                  │
│  auth / user / role / permission / audit                     │
│  · 每个函数内部判断 isMock() 决定走 Mock 还是 HTTP            │
└──────────────┬────────────────────────────┬─────────────────┘
               │ Mock=true                  │ Mock=false
┌──────────────▼──────────────┐  ┌──────────▼─────────────────┐
│ Mock 适配器                  │  │ utils/request.js           │
│ mock/adapter.js              │  │ · baseURL=VITE_API_BASE_URL│
│ · 模拟延迟 120~320ms         │  │ · 请求拦截器附加 JWT       │
│ · 数据对齐后端 model         │  │ · 响应拦截器统一错误处理   │
│ mock/database.js（种子）     │  └──────────┬─────────────────┘
└──────────────────────────────┘             │
                                             ▼
                                ┌────────────────────────────┐
                                │  Java 后端（实验一~五）     │
                                │  · 实验五 代理层鉴权        │
                                │  · 实验三 业务层            │
                                │  · 实验二 组合模式权限树    │
                                │  · 实验四 观察者审计日志    │
                                └────────────────────────────┘
```

## 二、组件树

```
App.vue
├── Login.vue（/login，独立布局）
│   ├── BaseButton
│   └── el-input / el-checkbox
│
└── AdminLayout.vue（受保护区域，统一系统框架）
    ├── AppHeader
    │   ├── Brand Logo（内联）
    │   └── UserMenu
    │       └── UserAvatar
    ├── AppSidebar
    │   └── menu-item × N（Active 由 meta.menuKey 驱动，菜单按权限码过滤）
    └── main.admin-main
        ├── AppBreadcrumb（数据来自路由 meta.breadcrumb）
        ├── page-header（标题 + 描述，来自路由 meta）
        └── <router-view>
            ├── UserManagement.vue
            │   ├── StatusBadge（角色标签 / 状态）
            │   ├── UserAvatar
            │   ├── BaseButton
            │   └── el-table / el-dialog / el-form / el-pagination
            ├── RoleManagement.vue
            │   ├── StatusBadge
            │   ├── PermissionTree  ← el-tree（父子联动产生半选）
            │   └── el-table / el-dialog / el-form / el-pagination
            ├── PermissionTree.vue
            │   └── el-tree（只读，permName / children）
            ├── AuditLog.vue
            │   ├── StatusBadge（成功/失败）
            │   ├── UserAvatar
            │   └── el-table / el-date-picker / el-dialog
            └── Overview.vue（入口卡片按权限过滤）
```

## 三、状态管理

```
stores/auth.js（Pinia）
├── state
│   ├── token        ← localStorage: rbac_token
│   ├── user         ← localStorage: rbac_user
│   └── permissions  ← 后端下发的权限码数组（唯一权限来源）
├── getters
│   ├── isLoggedIn
│   ├── displayName / displayEmail / roleLabel
└── actions
    ├── login()      → 调用 auth API，落盘 token/user/permissions
    ├── logout()     → 调后端登出（失败也清本地）
    ├── resetAuth()  → 401 时由 request.js 触发
    └── can(code) / canAny / canAll → 仅供 UI 使用
```

## 四、请求与错误处理链路

```
业务组件
  └─ api/user.js  getUsers()
       └─ request.get('/users', { params })
            ├─ 请求拦截器：Authorization: Bearer <token>
            └─ 响应拦截器
                 ├─ success=true   → 返回 body.data（解包）
                 ├─ success=false  → ElMessage.error + reject
                 ├─ HTTP 401       → clearAuth + resetAuth（Pinia）+ 提示过期 + 跳登录页（保留 redirect）
                 ├─ HTTP 403       → 提示权限不足
                 ├─ HTTP 500/502/503 → 提示服务器错误
                 └─ 网络异常        → 提示检查服务
```

## 五、路由守卫链路

```
router.beforeEach(to)
├─ to.path === '/login' && 已登录 → firstAccessiblePath(permissions)
├─ to.meta.public === true        → 放行
├─ !isLoggedIn                    → resetAuth() + 跳 /login?redirect=<原路径>
├─ meta.permission 不满足         → 提示 + 回 /overview
└─ 其他                            → 放行

router.afterEach(to)
└─ document.title = `${to.meta.title} · RBAC Access Console`
```

## 六、样式分层

```
styles/variables.css   Design Tokens（Figma 读取值 → CSS 变量）
        ↓  被引用
styles/global.css      Element Plus 主题覆盖（主色/圆角/控件高/表格/分页/弹窗/树）
styles/reset.css       基础重置
        ↓
组件 <style scoped>    仅组件自身布局，颜色与尺寸一律引用 var(--rb-*)
```

> 组件树与 API 调用关系的完整图示见 `images/frontend-architecture.png`，实验六报告见 `REPORT.md`。
