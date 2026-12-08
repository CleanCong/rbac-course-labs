-- =============================================================================
-- RBAC 权限系统 · 数据库初始化脚本（SQLite 族）
-- -----------------------------------------------------------------------------
-- 文件    : db/schema-sqlite.sql
-- 产品族  : SQLite 族（与 db/schema-mysql.sql 结构同构、语法与行为不同）
-- 目标库  : SQLite 3.24 及以上（需要 UPSERT 与表达式默认值能力）
-- 执行方式: sqlite3 rbac.db < schema-sqlite.sql
-- 幂等性  : 头部先 DROP，因此可反复执行
-- 成功判定: 末尾"自检"段落的查询返回预期结果
-- -----------------------------------------------------------------------------
-- 编码约定（与 MySQL 族一致，便于同一套执行器处理）
--   1. 本文件为 UTF-8 无 BOM
--   2. 语句以 ASCII 分号结尾，字符串常量与注释中不使用 ASCII 分号
--   3. 不使用 /* */ 块注释，只用 -- 行注释
--   4. 不使用 AUTOINCREMENT 之外的自增技巧，不使用 ATTACH
-- =============================================================================

-- -----------------------------------------------------------------------------
-- 0. 方言开关（本脚本最重要的三行之一）
-- -----------------------------------------------------------------------------
-- SQLite 的外键约束默认是【关闭】的，这与 MySQL 的默认行为相反。
-- 不开这个开关，REFERENCES 语法照样能建表成功，但约束完全不生效——
-- 插一条引用不存在主键的记录不会报错，是"静默放过"，比报错危险得多。
--
-- 【关键】PRAGMA 是连接级设置，只对当前连接有效。
--   本脚本执行完、连接关闭后，这个开关就失效了。
--   因此应用侧必须在"每次创建物理连接时"重新设置一次，
--   位置应在数据源/连接池的连接初始化处，而不是依赖本脚本。
--   这也是"建库脚本"与"连接配置"职责分离的典型例子。
PRAGMA foreign_keys = ON;

-- -----------------------------------------------------------------------------
-- 1. 清理（顺序与建表顺序相反，先关联表后主表）
-- -----------------------------------------------------------------------------
DROP TABLE IF EXISTS audit_log;
DROP TABLE IF EXISTS role_permissions;
DROP TABLE IF EXISTS user_roles;
DROP TABLE IF EXISTS permissions;
DROP TABLE IF EXISTS roles;
DROP TABLE IF EXISTS users;

-- -----------------------------------------------------------------------------
-- 2. users 用户表
-- -----------------------------------------------------------------------------
-- 与 MySQL 族的映射关系（语义等价，物理类型不同）：
--   BIGINT AUTO_INCREMENT     ->  INTEGER PRIMARY KEY AUTOINCREMENT
--   VARCHAR(n)                ->  TEXT
--   TINYINT                   ->  INTEGER
--   DATETIME                  ->  TEXT（存 'YYYY-MM-DD HH:MM:SS' 字符串）
--
-- 三处必须逐条注意的差异：
--   a) 自增主键只能写成 INTEGER PRIMARY KEY。SQLite 的 AUTOINCREMENT 只允许
--      用在 INTEGER PRIMARY KEY 上，写成 BIGINT PRIMARY KEY 会直接报错。
--      附带代价：AUTOINCREMENT 会额外维护一张 sqlite_sequence 表，
--      用于保证 ID 单调递增且不复用（普通 INTEGER PRIMARY KEY 允许复用已删除的 rowid）。
--   b) 时间默认值不能用 CURRENT_TIMESTAMP：SQLite 的 CURRENT_TIMESTAMP 返回【UTC】，
--      而 MySQL 的 CURRENT_TIMESTAMP 返回会话时区时间。同一个插入操作，
--      两库会相差一个时区（北京时间差 8 小时），使"切换后结果一致"的断言失效。
--      这里显式用 datetime('now','localtime') 对齐到本地时间。
--   c) 唯一约束的大小写敏感性：SQLite 默认比较规则是 BINARY（区分大小写），
--      而 MySQL 的 utf8mb4_0900_ai_ci 不区分大小写。
--      若不处理，Alice@x.com 与 alice@x.com 在 MySQL 上被判重复、在 SQLite 上不会。
--      这里给 username / email 显式加 COLLATE NOCASE 对齐语义
--      （注意 NOCASE 只处理 ASCII 大小写，不覆盖非 ASCII 字符）。
-- -----------------------------------------------------------------------------
CREATE TABLE users (
    id            INTEGER PRIMARY KEY AUTOINCREMENT,
    username      TEXT    NOT NULL COLLATE NOCASE,
    password_hash TEXT    NOT NULL,
    email         TEXT    NOT NULL COLLATE NOCASE,
    status        INTEGER NOT NULL DEFAULT 1,
    create_time   TEXT    NOT NULL DEFAULT (datetime('now', 'localtime')),
    CONSTRAINT uk_users_username UNIQUE (username),
    CONSTRAINT uk_users_email UNIQUE (email),
    CONSTRAINT ck_users_email_not_blank CHECK (email <> ''),
    CONSTRAINT ck_users_status CHECK (status IN (0, 1))
);

-- -----------------------------------------------------------------------------
-- 3. roles 角色表
-- -----------------------------------------------------------------------------
CREATE TABLE roles (
    id          INTEGER PRIMARY KEY AUTOINCREMENT,
    role_name   TEXT    NOT NULL,
    role_code   TEXT    NOT NULL,
    description TEXT    DEFAULT NULL,
    status      INTEGER NOT NULL DEFAULT 1 CHECK (status IN (0, 1)),
    create_time TEXT    NOT NULL DEFAULT (datetime('now', 'localtime')),
    CONSTRAINT uk_roles_role_name UNIQUE (role_name),
    CONSTRAINT uk_roles_role_code UNIQUE (role_code)
);

-- -----------------------------------------------------------------------------
-- 4. permissions 权限表
-- -----------------------------------------------------------------------------
-- 与 MySQL 族完全同构，唯一差别是不能写列/表注释（SQLite 无 COMMENT 语法）
-- 与表级选项。注释只能以 SQL 注释的形式记录在这里。
CREATE TABLE permissions (
    id          INTEGER PRIMARY KEY AUTOINCREMENT,
    parent_id   INTEGER DEFAULT NULL,
    perm_code   TEXT    NOT NULL,
    perm_name   TEXT    NOT NULL,
    resource    TEXT    NOT NULL,
    action      TEXT    NOT NULL,
    override_parent INTEGER NOT NULL DEFAULT 0,
    create_time TEXT    NOT NULL DEFAULT (datetime('now', 'localtime')),
    CONSTRAINT uk_permissions_perm_code UNIQUE (perm_code),
    CONSTRAINT uk_permissions_resource_action UNIQUE (resource, action),
    CONSTRAINT fk_permissions_parent FOREIGN KEY (parent_id)
        REFERENCES permissions (id) ON DELETE CASCADE
);

-- 自引用外键列：SQLite 不会像 InnoDB 那样自动补索引，这里显式建，与 MySQL 族保持一致的索引结构
CREATE INDEX idx_permissions_parent_id ON permissions (parent_id);

-- -----------------------------------------------------------------------------
-- 5. user_roles 用户-角色关联表
-- -----------------------------------------------------------------------------
CREATE TABLE user_roles (
    user_id INTEGER NOT NULL,
    role_id INTEGER NOT NULL,
    PRIMARY KEY (user_id, role_id),
    CONSTRAINT fk_user_roles_user FOREIGN KEY (user_id) REFERENCES users (id)
        ON DELETE CASCADE ON UPDATE RESTRICT,
    CONSTRAINT fk_user_roles_role FOREIGN KEY (role_id) REFERENCES roles (id)
        ON DELETE CASCADE ON UPDATE RESTRICT
);

-- SQLite 不会为外键列自动创建索引（MySQL 的 InnoDB 会自动补）。
-- 因此这里的 CREATE INDEX 不是"优化"，而是"补齐"：
-- 少了它，"按角色查用户"会退化为全表扫描。
CREATE INDEX idx_user_roles_role_id ON user_roles (role_id);

-- -----------------------------------------------------------------------------
-- 6. role_permissions 角色-权限关联表
-- -----------------------------------------------------------------------------
CREATE TABLE role_permissions (
    role_id       INTEGER NOT NULL,
    permission_id INTEGER NOT NULL,
    effect        TEXT    NOT NULL DEFAULT 'GRANT',
    PRIMARY KEY (role_id, permission_id),
    CONSTRAINT ck_role_permissions_effect CHECK (effect IN ('GRANT', 'DENY')),
    CONSTRAINT fk_role_permissions_role FOREIGN KEY (role_id) REFERENCES roles (id)
        ON DELETE CASCADE ON UPDATE RESTRICT,
    CONSTRAINT fk_role_permissions_permission FOREIGN KEY (permission_id) REFERENCES permissions (id)
        ON DELETE CASCADE ON UPDATE RESTRICT
);

-- 主键前缀是 role_id，"按权限反查角色"用不上它，补索引。
CREATE INDEX idx_role_permissions_permission_id ON role_permissions (permission_id);

-- -----------------------------------------------------------------------------
-- 7. audit_log 审计日志表（实验四新增）
-- -----------------------------------------------------------------------------
-- 只追加、不修改，业务表删行不带走历史，所以 operator_id 不建外键。
-- 时间列存 TEXT，格式仍是 yyyy-MM-dd HH:mm:ss，由应用层生成。
-- SQLite 的 AUTOINCREMENT 保证 id 单调递增且不复用，重放时可以按 id 排序。
-- -----------------------------------------------------------------------------
CREATE TABLE audit_log (
    id            INTEGER PRIMARY KEY AUTOINCREMENT,
    event_type    TEXT    NOT NULL,
    event_time    TEXT    NOT NULL,
    operator_id   INTEGER NULL,
    operator_name TEXT    NULL,
    details       TEXT    NULL
);

-- 审计页按时间倒序翻页、按类型筛选，两个索引各管一种查询。
CREATE INDEX idx_audit_log_event_time ON audit_log (event_time);
CREATE INDEX idx_audit_log_event_type ON audit_log (event_type);

-- =============================================================================
-- 8. 种子数据
-- =============================================================================
-- 与 MySQL 族逐行一致：主键显式指定、create_time 使用固定值。
-- 目的：使"切换到 SQLite 后查询结果与 MySQL 完全一致"这一断言可以被严格验证。
-- 密码哈希为示例值（对应明文 password），仅用于占位与演示。
-- =============================================================================

INSERT INTO users (id, username, password_hash, email, status, create_time) VALUES
(1, 'admin', '$2a$10$9viEOH3FJzwG5VnHStBHyOt21a7M9lRTLdcjISL72ndUpT99nobD.', 'admin@example.com', 1, '2026-01-01 08:00:00'),
(2, 'alice', '$2a$10$9viEOH3FJzwG5VnHStBHyOt21a7M9lRTLdcjISL72ndUpT99nobD.', 'alice@example.com', 1, '2026-01-01 08:10:00'),
(3, 'bob',   '$2a$10$9viEOH3FJzwG5VnHStBHyOt21a7M9lRTLdcjISL72ndUpT99nobD.', 'bob@example.com',   0, '2026-01-01 08:20:00');

INSERT INTO roles (id, role_name, role_code, description, create_time) VALUES
(1, 'ADMIN',    'ADMIN',    '系统管理员，拥有全部权限', '2026-01-01 08:00:00'),
(2, 'OPERATOR', 'OPERATOR', '业务操作员，可维护用户信息', '2026-01-01 08:00:00'),
(3, 'AUDITOR',  'AUDITOR',  '审计员，仅可查看',           '2026-01-01 08:00:00');

-- 8.3 权限（17 条：1 个根 + 4 个资源组 + 12 个叶子，组成三层树）
-- 组节点的 action 统一填 *，表示“整组”；叶子节点的 code 仍然是 resource:action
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

INSERT INTO user_roles (user_id, role_id) VALUES
(1, 1),
(2, 2),
(2, 3),
(3, 3);

-- 8.5 角色-权限（ADMIN 授一个组，OPERATOR 与 AUDITOR 逐条授叶子）
-- ADMIN 只写一行，授予 system 组，靠继承拿到整棵子树；
-- 展开后拿不到 user:delete，因为那一行标了 override_parent = 1。
INSERT INTO role_permissions (role_id, permission_id, effect) VALUES
(1, 1, 'GRANT'),
(2, 3, 'GRANT'), (2, 5, 'GRANT'), (2, 8, 'GRANT'), (2, 12, 'GRANT'),
(3, 3, 'GRANT'), (3, 8, 'GRANT'), (3, 12, 'GRANT'), (3, 17, 'GRANT');

-- =============================================================================
-- 9. 自检
-- =============================================================================
-- 结构自检（注意：结果里会出现 sqlite_sequence 与 sqlite_autoindex_*，
-- 它们分别是 AUTOINCREMENT 序列表和约束自动生成的索引，
-- 做两库结构比对时必须排除，否则会误判为"结构不一致"）：
-- SELECT name FROM sqlite_master WHERE type = 'table' ORDER BY name;
-- SELECT name, tbl_name FROM sqlite_master WHERE type = 'index' ORDER BY name;
--
-- 数据自检（期望 3 / 3 / 15 / 4 / 8 / 0）：
-- SELECT COUNT(*) FROM users;
-- SELECT COUNT(*) FROM roles;
-- SELECT COUNT(*) FROM permissions;
-- SELECT COUNT(*) FROM user_roles;
-- SELECT COUNT(*) FROM role_permissions;
-- SELECT COUNT(*) FROM audit_log;
--
-- 外键生效验证（必须报 "FOREIGN KEY constraint failed"，
-- 若插入成功，说明 PRAGMA foreign_keys 没有生效）：
-- INSERT INTO user_roles (user_id, role_id) VALUES (1, 999);
--
-- 唯一约束生效验证（必须报 "UNIQUE constraint failed"）：
-- INSERT INTO users (username, password_hash, email) VALUES ('admin', 'x', 'x@example.com');
--
-- 大小写去重验证（NOCASE 生效时应报 UNIQUE 冲突）：
-- INSERT INTO users (username, password_hash, email) VALUES ('ADMIN', 'x', 'y@example.com');
-- =============================================================================
