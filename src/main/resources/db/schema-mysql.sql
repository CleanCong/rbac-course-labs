-- =============================================================================
-- RBAC 权限系统 · 数据库初始化脚本（MySQL 族）
-- -----------------------------------------------------------------------------
-- 文件    : db/schema-mysql.sql
-- 产品族  : MySQL 族（与 db/schema-sqlite.sql 结构同构、语法不同）
-- 目标库  : MySQL 8.0.16 及以上（低于此版本 CHECK 约束会被解析后忽略）
-- 执行方式: mysql -u root -p --default-character-set=utf8mb4 <库名> < schema-mysql.sql
-- 前置条件: 库需已存在。脚本不写 CREATE DATABASE / USE，目的是让它能挂到任意库名上
--           建库命令（仅首次）：
--           mysql -u root -p -e "CREATE DATABASE IF NOT EXISTS rbac DEFAULT CHARACTER SET utf8mb4"
-- 幂等性  : 头部先 DROP，因此可反复执行，无需人工清库
-- 成功判定: 末尾"自检"段落的三条查询均返回预期结果
-- -----------------------------------------------------------------------------
-- 编码约定（供脚本执行器参考）
--   1. 本文件为 UTF-8 无 BOM
--   2. 语句以 ASCII 分号结尾。为避免简易切分器误判，字符串常量与注释中
--      一律不使用 ASCII 分号（中文分号不受影响）
--   3. 不使用 /* */ 块注释，只用 -- 行注释
-- =============================================================================

SET NAMES utf8mb4;

-- -----------------------------------------------------------------------------
-- 0. 清理
-- 删除顺序与建表顺序严格相反：先删关联表与日志表，再删三张主表。
-- 否则主表被外键引用，DROP 会失败。audit_log 没有外键，放最前面即可。
-- 注意：这里刻意不使用 SET FOREIGN_KEY_CHECKS=0 绕开顺序问题，
--       因为它会掩盖真实的依赖关系，使人失去"外键是否真的生效"的判断力。
-- -----------------------------------------------------------------------------
DROP TABLE IF EXISTS audit_log;
DROP TABLE IF EXISTS role_permissions;
DROP TABLE IF EXISTS user_roles;
DROP TABLE IF EXISTS permissions;
DROP TABLE IF EXISTS roles;
DROP TABLE IF EXISTS users;

-- -----------------------------------------------------------------------------
-- 1. users 用户表
-- -----------------------------------------------------------------------------
-- 字段决策记录：
--   id            BIGINT 自增。作为代理键，只承担"稳定标识"职责，不含业务含义。
--   username      VARCHAR(50) 唯一非空。登录名，长度覆盖常见账号体系。
--   password_hash VARCHAR(100)。BCrypt 输出固定 60 字符，取 100 是给将来换算法
--                 （如 Argon2）留余量。列名带 _hash 是刻意的：提醒使用者这里
--                 永远不存明文，且哈希不可逆。
--   email         VARCHAR(254)。254 是 RFC 5321 规定的邮件地址长度上限，不是随手取的。
--                 NOT NULL + UNIQUE + CHECK 三者配合：
--                   - UNIQUE 挡住重复注册
--                   - NOT NULL 挡住缺失
--                   - CHECK 挡住空串（注意 NOT NULL 拦不住 ''，而 '' 只能出现一次，
--                     第二个空串会撞唯一约束，报错信息与"邮箱重复"无法区分）
--   status        TINYINT。1=启用 0=禁用。
--                 NOT NULL 是 CHECK 生效的前提：CHECK 的语义是"结果不为 FALSE 即通过"，
--                 而 NULL 参与比较得到 UNKNOWN，会被放行。缺了 NOT NULL 这个约束就是纸糊的。
--   create_time   DATETIME 而非 TIMESTAMP：TIMESTAMP 会按会话时区换算存储值，
--                 换时区或换库后读出的时间会漂移。DATETIME 不换算，语义稳定。
-- 索引决策记录：
--   username / email 的唯一约束已经自带唯一索引，因此不再单独建普通索引。
--   （实验手册示例中额外写了 CREATE INDEX idx_username，属于冗余，此处去掉。）
--   唯一性的大小写敏感性由列的排序规则决定：utf8mb4_0900_ai_ci 是大小写不敏感的，
--   因此 Alice@x.com 与 alice@x.com 会被判为重复。这也是与 SQLite 族对齐的关键点。
-- -----------------------------------------------------------------------------
CREATE TABLE users (
    id            BIGINT       NOT NULL AUTO_INCREMENT           COMMENT '用户主键',
    username      VARCHAR(50)  NOT NULL                           COMMENT '登录名，全局唯一',
    password_hash VARCHAR(100) NOT NULL                           COMMENT '密码哈希，不可逆',
    email         VARCHAR(254) NOT NULL                           COMMENT '邮箱，全局唯一',
    status        TINYINT      NOT NULL DEFAULT 1                 COMMENT '账号状态 1=启用 0=禁用',
    create_time   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    PRIMARY KEY (id),
    UNIQUE KEY uk_users_username (username),
    UNIQUE KEY uk_users_email (email),
    CONSTRAINT ck_users_email_not_blank CHECK (email <> ''),
    CONSTRAINT ck_users_status CHECK (status IN (0, 1))
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_0900_ai_ci
  COMMENT = '系统用户表';

-- -----------------------------------------------------------------------------
-- 2. roles 角色表
-- -----------------------------------------------------------------------------
-- 角色是"权限的集合"，本身不承载任何权限明细，明细在 role_permissions 中。
-- role_name 唯一，使"按名称取角色"可以走索引，也防止同名角色。
-- description 允许为空：它是描述性文本，缺失不影响业务正确性。
-- -----------------------------------------------------------------------------
CREATE TABLE roles (
    id          BIGINT       NOT NULL AUTO_INCREMENT COMMENT '角色主键',
    role_name   VARCHAR(50)  NOT NULL                COMMENT '角色名，全局唯一',
    role_code   VARCHAR(50)  NOT NULL                COMMENT '角色标识，全局唯一',
    description VARCHAR(200) DEFAULT NULL            COMMENT '角色说明',
    status      TINYINT      NOT NULL DEFAULT 1      COMMENT '状态：1 启用，0 禁用',
    create_time DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    PRIMARY KEY (id),
    UNIQUE KEY uk_roles_role_name (role_name),
    UNIQUE KEY uk_roles_role_code (role_code),
    CONSTRAINT ck_roles_status CHECK (status IN (0, 1))
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_0900_ai_ci
  COMMENT = '角色表';

-- -----------------------------------------------------------------------------
-- 3. permissions 权限表
-- -----------------------------------------------------------------------------
-- 一条权限 = "对哪类资源（resource）做哪种动作（action）"。
--   resource  资源类型，如 user / role / perm。它是"类型"而非"某条数据"，
--             若写成某条具体记录，就从功能权限跨到了数据权限，那是另一个复杂度层级。
--   action    业务动作，如 read / add / update / delete / assign。
--             取值来自用例而非 CRUD 映射，因为 update 一个词无法区分
--             "改名"与"改权限分配"这两种风险等级完全不同的操作。
--   perm_code 对外稳定标识，形如 user:add，供代码判定、接口注解、日志引用。
--             它由 resource + action 派生，但依然单独存列，理由是：
--               a) 对外引用的是可读的业务标识，而不是会随重建库变化的代理键 id
--               b) 权限判定是 WHERE perm_code = ? 的等值查询，拼接表达式走不了索引
--               c) 被约束固化为候选键的"冗余"不违反范式，见下方唯一约束
-- 唯一约束设计：
--   uk_permissions_perm_code            权限码不重复
--   uk_permissions_resource_action      同一资源的同一动作只能有一条权限
--   第二条是实验手册示例中缺失的，但它是真实业务规则：
--   否则 user:add 与 user:create 可以并存，同一动作出现两条权限，授权语义立刻分裂。
-- -----------------------------------------------------------------------------
CREATE TABLE permissions (
    id          BIGINT       NOT NULL AUTO_INCREMENT COMMENT '权限主键',
    parent_id   BIGINT       DEFAULT NULL            COMMENT '父权限主键，NULL 表示根节点',
    perm_code   VARCHAR(100) NOT NULL                COMMENT '权限码，叶子形如 resource:action，组节点直接用资源名',
    perm_name   VARCHAR(100) NOT NULL                COMMENT '权限显示名',
    resource    VARCHAR(50)  NOT NULL                COMMENT '资源类型',
    action      VARCHAR(50)  NOT NULL                COMMENT '业务动作，组节点固定填 *',
    override_parent TINYINT  NOT NULL DEFAULT 0      COMMENT '是否切断父级授权下传，1 表示本节点及子树不接收祖先传来的权限',
    create_time DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    PRIMARY KEY (id),
    UNIQUE KEY uk_permissions_perm_code (perm_code),
    UNIQUE KEY uk_permissions_resource_action (resource, action),
    KEY idx_permissions_parent_id (parent_id),
    CONSTRAINT fk_permissions_parent FOREIGN KEY (parent_id)
        REFERENCES permissions (id) ON DELETE CASCADE
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_0900_ai_ci
  COMMENT = '权限表';

-- -----------------------------------------------------------------------------
-- 4. user_roles 用户-角色关联表
-- -----------------------------------------------------------------------------
-- 多对多关系的落地方式：引入"联系实体"，主键由两端外键联合构成。
-- 复合主键天然保证了"同一用户不会被重复授予同一角色"，无需额外的唯一约束。
-- 若改成自增 id 作主键，则必须补 UNIQUE(user_id, role_id)，
-- 否则重复授权会成为可能——这是"代理键换自然键"必须付出的代价。
-- 删除策略 ON DELETE CASCADE：
--   关联记录是纯关系数据，主体消失后它既无意义也无信息价值，级联删除不会丢信息。
--   这是"把规则下沉到数据库"的取舍：好处是不会产生孤儿行，
--   代价是删除的副作用被隐藏在数据库层面，应用层必须知情。
-- -----------------------------------------------------------------------------
CREATE TABLE user_roles (
    user_id BIGINT NOT NULL COMMENT '用户主键',
    role_id BIGINT NOT NULL COMMENT '角色主键',
    PRIMARY KEY (user_id, role_id),
    KEY idx_user_roles_role_id (role_id),
    CONSTRAINT fk_user_roles_user FOREIGN KEY (user_id) REFERENCES users (id)
        ON DELETE CASCADE ON UPDATE RESTRICT,
    CONSTRAINT fk_user_roles_role FOREIGN KEY (role_id) REFERENCES roles (id)
        ON DELETE CASCADE ON UPDATE RESTRICT
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_0900_ai_ci
  COMMENT = '用户角色关联表';

-- 为什么还要显式建 idx_user_roles_role_id：
--   复合主键 (user_id, role_id) 的索引以 user_id 为最左前缀，
--   "查某角色下有哪些用户" 这种按 role_id 的查询用不上它。
--   InnoDB 其实会为外键列自动补一个索引，此处显式声明是为了：
--     a) 索引有稳定可预期的名字，便于两库结构比对
--     b) SQLite 族不会自动建，显式写法让两族脚本结构对齐

-- -----------------------------------------------------------------------------
-- 5. role_permissions 角色-权限关联表
-- -----------------------------------------------------------------------------
-- 与 user_roles 完全同构：复合主键 + 两条外键 + 为第二个外键列补索引。
-- 索引方向与 user_roles 相反：主键前缀是 role_id，
-- 因此需要额外索引的是 permission_id（"查某权限被哪些角色拥有"）。
-- -----------------------------------------------------------------------------
CREATE TABLE role_permissions (
    role_id       BIGINT      NOT NULL COMMENT '角色主键',
    permission_id BIGINT      NOT NULL COMMENT '权限主键',
    effect        VARCHAR(10) NOT NULL DEFAULT 'GRANT' COMMENT 'GRANT 授予，DENY 明确拒绝；拒绝优先于任何来源的授予',
    PRIMARY KEY (role_id, permission_id),
    KEY idx_role_permissions_permission_id (permission_id),
    CONSTRAINT ck_role_permissions_effect CHECK (effect IN ('GRANT', 'DENY')),
    CONSTRAINT fk_role_permissions_role FOREIGN KEY (role_id) REFERENCES roles (id)
        ON DELETE CASCADE ON UPDATE RESTRICT,
    CONSTRAINT fk_role_permissions_permission FOREIGN KEY (permission_id) REFERENCES permissions (id)
        ON DELETE CASCADE ON UPDATE RESTRICT
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_0900_ai_ci
  COMMENT = '角色权限关联表';

-- =============================================================================
-- 6. audit_log 审计日志表（实验四新增）
-- =============================================================================
-- 为什么单独一张表，而不是写进业务表：
--   审计是"某个动作发生过"的记录，和"当前状态是什么"是两件事。业务行可以被改、
--   被删，审计行不能。分表之后，业务表的删除不会带走历史。
--
-- 为什么 operator_id 不建外键：
--   审计要保留历史。用户被删除后，他做过的事仍然是事实，外键会逼着我们在
--   "删用户"和"留日志"之间二选一。这里只存操作人主键的快照，不保证它还能查到。
--
-- 为什么 details 用 TEXT 而不是拆成多列：
--   不同事件的详情字段不同（登录带 reason，授权带 permissionIds），
--   拆列会得到一张宽表，大半列是空的。存成 k=v 文本，由应用层负责编解码。
--
-- 索引按查询方式给：审计页大多按时间倒序翻页，按类型筛选也很常见。
-- 没有给 operator_id 建索引，因为当前没有"按人查全部操作"的入口；
-- 真要做，再补一个即可，索引不是越多越好。
-- -----------------------------------------------------------------------------
CREATE TABLE audit_log (
    id            BIGINT      NOT NULL AUTO_INCREMENT COMMENT '日志主键',
    event_type    VARCHAR(64) NOT NULL COMMENT '事件类型，如 LOGIN_SUCCESS、PERMISSION_ASSIGN',
    event_time    DATETIME    NOT NULL COMMENT '事件发生时间，由应用层生成',
    operator_id   BIGINT      NULL COMMENT '操作人主键快照，未知时为 NULL',
    operator_name VARCHAR(50) NULL COMMENT '操作人名称快照',
    details       TEXT        NULL COMMENT '事件详情，k=v 形式，由应用层编解码',
    PRIMARY KEY (id),
    KEY idx_audit_log_event_time (event_time),
    KEY idx_audit_log_event_type (event_type)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_0900_ai_ci
  COMMENT = '业务事件审计日志表';

-- =============================================================================
-- 7. 种子数据
-- =============================================================================
-- 设计约束：
--   1. 主键显式指定，不依赖自增序列。两族的自增起点与序列维护方式不同，
--      显式给值才能保证两个库的数据逐行一致，便于"切换后结果一致"的断言。
--   2. create_time 全部使用固定值，同理：不依赖数据库的当前时间。
--      这也是刻意的示范——时间应由应用层产生，数据库只负责存储，
--      否则 MySQL 与 SQLite 对"当前时间"的理解不同（后者返回 UTC），会造成静默偏差。
--   3. 密码哈希为示例值（对应明文 password），仅用于占位与演示。
--      BCrypt 每次加密带随机盐，同一明文两次结果不同，因此不要试图用
--      "两次哈希相等"来验证，只能用 verify 校验。
-- =============================================================================

-- 7.1 用户（3 条）
INSERT INTO users (id, username, password_hash, email, status, create_time) VALUES
(1, 'admin',  '$2a$10$9viEOH3FJzwG5VnHStBHyOt21a7M9lRTLdcjISL72ndUpT99nobD.', 'admin@example.com', 1, '2026-01-01 08:00:00'),
(2, 'alice',  '$2a$10$9viEOH3FJzwG5VnHStBHyOt21a7M9lRTLdcjISL72ndUpT99nobD.', 'alice@example.com', 1, '2026-01-01 08:10:00'),
(3, 'bob',    '$2a$10$9viEOH3FJzwG5VnHStBHyOt21a7M9lRTLdcjISL72ndUpT99nobD.', 'bob@example.com',   0, '2026-01-01 08:20:00');

-- 7.2 角色（3 条）
INSERT INTO roles (id, role_name, role_code, description, create_time) VALUES
(1, 'ADMIN',    'ADMIN',    '系统管理员，拥有全部权限', '2026-01-01 08:00:00'),
(2, 'OPERATOR', 'OPERATOR', '业务操作员，可维护用户信息', '2026-01-01 08:00:00'),
(3, 'AUDITOR',  'AUDITOR',  '审计员，仅可查看',           '2026-01-01 08:00:00');

-- 7.3 权限（17 条：1 个根 + 4 个资源组 + 12 个叶子，组成三层树）
-- 组节点的 action 统一填 *，表示“整组”，不需要具体动作；叶子节点的 code 仍然是 resource:action
-- override_parent 是权限定义层面的标记：标为 1 的节点不参与继承，只能被单独授予。
-- 种子数据里全部为 0，因为这类标记应该由管理员在定义权限时按需设置，
-- 把它固化在初始数据里会让“管理员删不了用户”看起来像 bug。
INSERT INTO permissions (id, parent_id, perm_code, perm_name, resource, action, override_parent, create_time) VALUES
(1,  NULL, 'system',      '系统管理',     'system', '*',      0, '2026-01-01 08:00:00'),
(2,  1,    'user',        '用户管理',     'user',   '*',      0, '2026-01-01 08:00:00'),
(3,  2,    'user:read',   '查看用户',     'user',   'read',   0, '2026-01-01 08:00:00'),
(4,  2,    'user:add',    '新增用户',     'user',   'add',    0, '2026-01-01 08:00:00'),
(5,  2,    'user:update', '修改用户',     'user',   'update', 0, '2026-01-01 08:00:00'),
(6,  2,    'user:delete', '删除用户',     'user',   'delete', 0, '2026-01-01 08:00:00'),
(7,  1,    'role',        '角色管理',     'role',   '*',      0, '2026-01-01 08:00:00'),
(8,  7,    'role:read',   '查看角色',     'role',   'read',   0, '2026-01-01 08:00:00'),
(9,  7,    'role:add',    '新增角色',     'role',   'add',    0, '2026-01-01 08:00:00'),
(10, 7,    'role:assign', '分配角色权限', 'role',   'assign', 0, '2026-01-01 08:00:00'),
(11, 1,    'perm',        '权限管理',     'perm',   '*',      0, '2026-01-01 08:00:00'),
(12, 11,   'perm:read',   '查看权限',     'perm',   'read',   0, '2026-01-01 08:00:00'),
(13, 11,   'perm:assign', '分配用户角色', 'perm',   'assign', 0, '2026-01-01 08:00:00'),
(14, 7,    'role:update', '修改角色',     'role',   'update', 0, '2026-01-01 08:00:00'),
(15, 7,    'role:delete', '删除角色',     'role',   'delete', 0, '2026-01-01 08:00:00'),
(16, 1,    'audit',       '审计管理',     'audit',  '*',      0, '2026-01-01 08:00:00'),
(17, 16,   'audit:read',  '查看审计日志', 'audit',  'read',   0, '2026-01-01 08:00:00');

-- 7.4 用户-角色（4 条，注意 alice 拥有两个角色，用于验证多角色场景）
INSERT INTO user_roles (user_id, role_id) VALUES
(1, 1),
(2, 2),
(2, 3),
(3, 3);

-- 7.5 角色-权限（ADMIN 授一个组，OPERATOR 与 AUDITOR 逐条授叶子）
-- 这里刻意把两种写法并排放：ADMIN 只写一行，授予 system 组，靠继承拿到整棵子树；
-- OPERATOR 和 AUDITOR 逐条授叶子，权限范围写得死，加一条新权限不会自动跑进来。
-- effect 为 GRANT 表示授予，DENY 表示明确拒绝，拒绝优先于任何来源的授予。
-- 种子数据里没有 DENY：管理员本来就该有全部权限，拒绝的场景在演示和测试里现场构造。
INSERT INTO role_permissions (role_id, permission_id, effect) VALUES
(1, 1, 'GRANT'),
(2, 3, 'GRANT'), (2, 5, 'GRANT'), (2, 8, 'GRANT'), (2, 12, 'GRANT'),
(3, 3, 'GRANT'), (3, 8, 'GRANT'), (3, 12, 'GRANT'), (3, 17, 'GRANT');

-- =============================================================================
-- 8. 自检
-- =============================================================================
-- 期望结果：6 张表 / 3 行 / 15 行 / 4 行 / 8 行 / 0 行
-- SELECT table_name FROM information_schema.tables WHERE table_schema = DATABASE();
-- SELECT COUNT(*) AS users_cnt FROM users;
-- SELECT COUNT(*) AS perms_cnt FROM permissions;
-- SELECT COUNT(*) AS ur_cnt FROM user_roles;
-- SELECT COUNT(*) AS rp_cnt FROM role_permissions;
-- SELECT COUNT(*) AS audit_cnt FROM audit_log;
--
-- 外键生效验证（应报错 1452，若插入成功则外键未生效）：
-- INSERT INTO user_roles (user_id, role_id) VALUES (1, 999);
--
-- 唯一约束生效验证（应报错 1062）：
-- INSERT INTO users (username, password_hash, email) VALUES ('admin', 'x', 'x@example.com');
--
-- 空串拦截验证（应报错 3819，CHECK 生效）：
-- INSERT INTO users (username, password_hash, email) VALUES ('carol', 'x', '');
-- =============================================================================
