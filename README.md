# RBAC 权限系统

软件体系结构课程实验：用单例模式管理连接池，用抽象工厂封装 DAO 层的数据库产品族，用组合模式把权限组织成树，用观察者模式把审计、日志、告警从业务逻辑里剥离，业务层用编程式事务保证分配操作的原子性。同一段业务代码可以在 MySQL 与 SQLite 上原样运行。实验六在这个后端之上补了一个 Vue 3 + Element Plus 的管理控制台，源码在 `frontend/`；同时新增 `com.rbac.web`，用 JDK HttpServer 暴露 REST、JWT 与 CORS，权限校验仍走实验五的代理层。角色表补了 `role_code`，用户服务补了 `deleteUser`，前端与后端在 SQLite 上完成真实联调。

## 实现要点

三张实体表、两张联系表加一张审计表构成 RBAC 模型；四个 DAO 接口与一个 DaoFactory 接口是产品规格，MySQL 与 SQLite 各有一套实现；DataSourceManager 是全局单例，用双重检查锁定实现延迟加载，构造器里加了反射防护；连接池是自己写的，close() 通过动态代理改成归还。

业务层是三个服务接口与实现：用户、角色、权限各一个，按业务实体拆而不是按操作类型拆。分配角色与分配权限都是“先清空再写入”，包在同一个事务里；事务用 ThreadLocal 把连接绑在线程上，DAO 接口一个字都没改。

权限这一块做了两件事。一是把权限表改成带 parent_id 的三层树（system → user → user:add），组合模式按它建树，透明式与安全式各一套，客户端不需要区分单个权限和一组权限。二是权限计算分四个方向：授予组时向下展开整棵子树，明确拒绝时同样连带整支，两者做差集（拒绝优先），最后向上补出菜单需要的路径标识。拒绝写在 role_permissions 的 effect 列上，与授予共用一张表，因为“谁被拒绝”是授权关系的属性，不是权限本身的属性。

换数据库时改配置里的 db.current 一行即可，Java 源码不动。新增第三个数据库只需要新增类与脚本，已有文件不用修改。

实验五在客户端和业务接口之间加了一层保护代理。静态代理 `UserPermissionCheckProxy` / `RolePermissionCheckProxy` 实现原接口，动态代理用 JDK `Proxy` + `InvocationHandler` 为 Secured 接口生成代理；权限码由 `PermissionMapping` 统一维护，注解 `@RequiresPermission` 只加在新接口上，实验三原接口不动。校验通过实验三的 `getUserPermissionCodes` 计算权限，审计复用实验四的 `SecurityAuditEvent → EventSubject → AuditLogListener`，代理链外层再叠日志代理并做参数脱敏。评审后又补了一层身份有效性校验：每次受保护调用都回库确认用户仍然存在且启用，禁用用户的旧上下文会被拒绝，`PermissionCheckSupport` 不会拿一个失效的 id 继续算权限。

实验四在业务层外面加了一条事件通知链。`BusinessEventSubject` 维护监听器列表，用户、角色、权限三个服务共用同一个主题；登录、授权、角色变更在事务提交后发布事件，`AuditLogListener` 写审计表，`ConsoleLogListener` 打印，`AlertListener` 处理连续失败与敏感权限。订阅关系可以运行时增删，单个监听器抛异常不影响其他监听器，也不影响已经提交的业务。异步通知用 `AsyncEventSubject` 装饰同步主题，业务线程只负责入队，监听器由单独的工作线程执行。

## 快速开始

只想先确认程序能跑起来，用 SQLite 这条路径，不需要安装任何数据库：

```
run.bat sqlite
```

macOS 或 Linux 用 `./run.sh sqlite`。看到"单个族内的 13 项业务操作已全部执行通过"就说明正常，退出码是 0。

实验三的业务层演示是另一个入口，同样不需要 MySQL：

```
mvn clean package
java -cp "target/classes;target/lib/*" com.rbac.demo.BusinessClient sqlite
```

它会先跑成功路径（注册、登录、建角色、分配、算权限、建树、分页），再跑失败路径（十三种拒绝各触发一次），最后验证事务回滚。全部通过时退出码是 0。

实验四的事件通知演示是第三个入口，同样只需要 SQLite：

```
run.bat monitor sqlite
```

它会注册审计、控制台、告警三个监听器，依次演示正常登录、连续失败、权限分配、角色分配、注销监听器、异常隔离，最后打印审计记录并对比同步与异步的耗时。

实验五的 API 安全演示是第四个入口：

```
run.bat security sqlite
```

它会创建 guest 用户和空权限角色，依次走静态代理、动态代理、代理链，演示 admin 允许、guest 拒绝、未登录拒绝、login 免检，最后打印 `SECURITY_AUDIT` 审计记录。

实验六的后端 REST 服务由 `com.rbac.web` 提供（JDK HttpServer + Gson + JWT + CORS），复用前面几个实验的服务与代理层：

```
mvn clean package
run.bat api sqlite
```

默认监听 8080，启动时重建表与种子，演示账号 `admin / password`、`alice / password`、`bob`（禁用）。

前端在 `frontend/`，单独运行，不影响 Java 侧的构建：

```
cd frontend
npm install
copy .env.example .env.development
npm run dev
```

Mock 模式默认开启；要连真实后端用独立的环境文件与脚本：`npm run dev:real`（`.env.real` 里 `VITE_USE_MOCK=false`）。命令行临时覆盖 `VITE_USE_MOCK=false npm run dev` 会被 `.env.development` 改回去，不可靠。

打开 http://127.0.0.1:5178/ 。当前默认 `VITE_USE_MOCK=true`，五个业务页与权限树页可独立演示；真实后端接口与 CORS 的补齐步骤见 `frontend/docs/API-INTEGRATION.md`。

想跑完整的双数据库比对，先建一个空库并把 db.properties 里的账号密码换成自己的，然后执行：

```
mysql -u root -p -e "CREATE DATABASE IF NOT EXISTS rbac DEFAULT CHARACTER SET utf8mb4;"
run.bat
```

不借助脚本的话，等价命令是（最后加不加族名决定跑一族还是跑全部）：

```
mvn clean package
java -cp "target/classes;target/lib/*" com.rbac.demo.DemoMain sqlite
```

需要密码的那一步没做之前，就用带 sqlite 的这一条，程序不会去碰 MySQL。

Linux 或 macOS 把分号换成冒号。详细的运行步骤、预期输出和常见报错的处理写在[评审运行说明](docs/06-评审运行说明.md)里。

## 文档

文档按实验分组，各自对应手册的条目。实验二最初按老师安排跳过、后来补做，所以它的编号排在实验三之后。

先看 [文档索引](docs/00-索引.md)，它说明每份文档管什么，以及建议的阅读顺序。

实验一（对应手册五条要求，一份对一个）：

- [数据库设计文档](docs/01-数据库设计文档.md)：对应第一条。设计思路、ER 图、六张表的完整结构、每条约束挡掉的坏数据、索引取舍、范式分析、两套脚本的方言差异
- [项目配置文档](docs/02-项目配置文档.md)：对应第二条。配置文件的分组方式、十个配置项的含义、四处容易配错的地方、切换数据源的三种做法与切换语义
- [设计说明书](docs/03-设计说明书.md)：对应第三条。分层与依赖方向、单例的选型与线程安全论证、抽象工厂的产品族划分与开闭原则、两模式协同、与 Spring JdbcTemplate 和 MyBatis 的对比
- [问题与解决方案](docs/04-问题与解决方案.md)：对应第四条。五个问题，涉及方言行为、错误语义、时间处理、模式防护和验证方法
- [初始化脚本与测试数据](docs/05-初始化脚本与测试数据.md)：对应第五条。脚本放在 resource 的原因、脚本的五段结构、种子数据的构成、执行与验证方法

实验二：

- [设计说明书](docs/09-实验二-设计说明书.md)：对应手册 2.3 的设计说明要求，3213 字。组合模式的选型论证、透明式与安全式的对比、递归遍历的风险与迭代改造、与实验一 DAO 层的协同、在菜单和组织结构管理中的复用，最后附三项加分项各自解决什么问题
- 类图见 `docs/images/组合模式类图.png`，左右并排放着两套结构
- [问题与解决方案](docs/10-实验二-问题与解决方案.md)：对应问题记录要求。五个问题，涉及 SQLite 驱动读 NULL、组节点校验、种子改动与旧断言、缓存与对象生命周期、级联删除的破坏性

实验三：

- [设计说明书](docs/07-实验三-设计说明书.md)：对应手册 2.3 的设计说明要求。模块划分与职责、分配业务的流程、权限计算的算法、校验与异常的策略、与实验一和实验二的协同、事务边界
- [问题与解决方案](docs/08-实验三-问题与解决方案.md)：对应手册 2.3 的问题记录要求。五个问题，涉及示例代码缺事务、权限树缺父子字段、密码校验异常、LIKE 通配符转义、禁用角色未过滤
- 类图见 `docs/images/业务层类图.png`，设计说明书里有引用

实验四：

- [设计说明书](docs/11-实验四-设计说明书.md)：对应手册 2.3 的设计说明要求。观察者模式的适用场景、事件分类与属性、三个监听器的职责、发布时机与事务边界、异常隔离、与实验一和实验三的协同，最后附完整集成与异步通知两项加分项
- [问题与解决方案](docs/12-实验四-问题与解决方案.md)：对应问题记录要求。五个问题，涉及事务内通知、操作人上下文泄漏、异步断言早于监听器、告警计数不分用户、线程池关闭后丢事件
- 类图见 `docs/images/观察者模式类图.png`，登录时序见 `docs/images/登录时序图.png`

实验五：

- [设计说明书](docs/13-实验五-设计说明书.md)：对应手册 2.3 的设计说明要求。代理模式的适用场景、静态与动态代理的对比、注解驱动与权限映射、代理链与日志、与实验三权限计算和实验四审计的集成、异常与安全边界
- [问题与解决方案](docs/14-实验五-问题与解决方案.md)：对应问题记录要求。五个问题，涉及权限查询递归、动态代理的 Method.invoke 声明类不匹配、注解与映射漂移、未登录被记成 system、日志代理泄露明文密码
- 类图见 `docs/images/代理模式类图.png`，静态/动态时序图和 API 安全校验流程图在 `docs/images/` 下

实验六（前端，源码在 `frontend/`）：

- [实验报告](frontend/docs/REPORT.md)：设计稿截图、设计令牌、组件映射、前端架构图、API 封装、路由与权限、测试结果、问题记录
- [前端对接说明](frontend/docs/API-INTEGRATION.md)：≥800 字，覆盖设计转化、API 封装、守卫、权限边界、联调步骤
- [验收报告](frontend/docs/ACCEPTANCE.md)：按实验六评分项逐条自检，46/46 功能断言、28/28 视觉断言、47/47 真实联调断言、视觉差异 2.69%~4.48%
- [Figma → Vue 映射](frontend/docs/FIGMA-VUE-MAPPING.md)：页面与组件映射；22 张设计稿截图在 `frontend/docs/images/figma/`
- 前端架构图见 `frontend/docs/images/frontend-architecture.png`

全程通用：

- [评审运行说明](docs/06-评审运行说明.md)：环境检查、一键运行、在 IDEA 里运行、十八个可运行程序的跑法、报错对照

## 验证

| 程序 | 覆盖内容 | 结果 |
| --- | --- | --- |
| SingletonPoolTest | 延迟加载、并发取实例唯一、借还计数、借用超时、切换失败不移动指针、反射与序列化防护、关闭清理 | 25 项通过 |
| DaoIntegrationTest（sqlite） | 四个 DAO 的增删改查、关联查询、五类错误翻译、审计日志读写 | 59 项通过 |
| DaoIntegrationTest（mysql） | 同上，除两项依赖 ignore_check_constraints 的用例 | 57 项通过 |
| DemoMain | 同一段业务代码在两族上运行并逐项比对 | 13 项观测值一致 |
| ServiceIntegrationTest（sqlite） | 注册登录、状态管理、角色 CRUD、两类分配、权限计算与继承、权限树、分页、事务回滚、异常分类 | 99 项通过 |
| ServiceIntegrationTest（mysql） | 同上 | 99 项通过 |
| BusinessClient | 成功路径、失败路径、事务回滚三段演示 | 三段全通过 |
| CompositeClient | 透明式与安全式的客户端写法对比 | 13 项通过 |
| CompositePatternTest | 递归校验、叶子异常、路径回推、两套接口差异 | 36 项通过 |
| InheritanceTest（两族） | 整树展开、向上补祖先、拒绝优先、路径验证 | 43 项通过 |
| DynamicTreeTest（两族） | 增删节点、移动与环检测、用户维度路径校验 | 34 项通过 |
| CacheTest（两族） | 两类缓存的命中与失效，八种写操作后的一致性（含用户启停、改资料改状态） | 21 项通过 |
| ObserverTest（sqlite） | 主题注册/注销/异常隔离、登录成败事件、审计落库、角色与权限变更、操作人上下文 | 36 项通过 |
| AsyncObserverTest | 入队立即返回、flush 后执行完、异常隔离、注销、关闭后退回同步 | 8 项通过 |
| MonitorClient | 六个事件场景、审计查询、同步与异步耗时对比 | 15 项检查通过 |
| AnnotationProxyTest | Secured 注解、公开方法白名单、注解与映射一致性、异常继承、审计事件契约、CHECK_FAILED | 15 项通过 |
| StaticProxyTest（sqlite） | 静态代理实现、admin 允许、guest 拒绝、未登录、login 免检、拒绝时不执行业务 | 10 项通过 |
| DynamicProxyTest（sqlite） | JDK 动态代理、原接口回落、业务异常透传、两种建树、SecuredRoleService 代理 | 12 项通过 |
| SecurityIntegrationTest（sqlite） | admin/guest/未登录、授权后立即允许、角色与用户禁用后立即拒绝、启用后恢复、SECURITY_AUDIT | 16 项通过 |
| SecurityClient | 静态/动态/代理链演示、guest 拒绝、审计查询 | 17 项检查通过 |
| 前端功能验收（verify-full） | 五页、权限树、路由守卫、按钮置灰、审计筛选 | 46 项通过 |
| 前端视觉差异（verify-diff） | 1440×900 叠图，Δ>96 记结构差异 | 2.69%~4.48%（阈值 10%） |
| 前端视觉验收（verify-visual） | 16 项关键尺寸 + 权限联动 | 28 项通过 |
| 实验六真实联调（verify-real） | 登录、越权 403、用户/角色 CRUD、审计落库、权限缓存 | 47 项通过（SQLite） |

## 实验路线

本课程共六次实验，每一次都在上一次的工程上增量开发，不在新工程里重写。每次交付时在主线上打一个标签，交付物从标签导出，所以早期版本随时可以取回。

| 实验 | 主题 | 关键设计模式 | 状态 |
| --- | --- | --- | --- |
| 实验 1 | 系统基础架构搭建 | 单例、抽象工厂 | 已完成，标签 lab1 |
| 实验 2 | 业务逻辑层与组合模式 | 组合 | 已完成，标签 lab2（初始跳过，后补做） |
| 实验 3 | 业务逻辑层核心业务实现 | 业务层调用、编程式事务 | 已完成，标签 lab3 |
| 实验 4 | 系统监控与观察者模式 | 观察者 | 已完成，标签 lab4 |
| 实验 5 | API 安全控制与代理模式 | 代理 | 已完成，原始标签 lab5，修订版 lab5-fix |
| 实验 6 | 前端对接与界面实现 | 分层调用 | 已完成，标签 lab6，源码在 `frontend/` |

新增实验时的约定：包按层继续向下扩（service、pattern、event、security），装配点仍然只有 Assembly 一处，数据库改动只做加法并且两族脚本一起改，文档按实验编号往后追加，不改已有章节。实验六是前端工程，独立放在 `frontend/`，只通过 REST 契约与后端对接，不把 Node 依赖混进 Maven 构建。


