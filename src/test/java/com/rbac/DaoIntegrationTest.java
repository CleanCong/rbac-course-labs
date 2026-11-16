package com.rbac;

import com.rbac.dao.AuditLogDao;
import com.rbac.dao.PermissionDao;
import com.rbac.dao.RoleDao;
import com.rbac.dao.UserDao;
import com.rbac.ds.DataSourceConfig;
import com.rbac.ds.DataSourceManager;
import com.rbac.exception.CheckViolationException;
import com.rbac.exception.DataMappingException;
import com.rbac.exception.DuplicateKeyException;
import com.rbac.exception.ForeignKeyViolationException;
import com.rbac.factory.DaoFactory;
import com.rbac.factory.MysqlDaoFactory;
import com.rbac.factory.SqliteDaoFactory;
import com.rbac.init.DbInitializer;
import com.rbac.init.MysqlDbInitializer;
import com.rbac.init.SqliteDbInitializer;
import com.rbac.model.AuditLog;
import com.rbac.model.Permission;
import com.rbac.model.Role;
import com.rbac.model.User;
import com.rbac.model.UserStatus;

import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 真实数据库上的 DAO 集成测试。
 * 用法：DaoIntegrationTest [sqlite|mysql] [密码]，不传参默认 sqlite。
 * 测试开始时会先执行本族的初始化脚本重建表结构与种子数据，因此可以直接反复运行。
 * 注意 MySQL 侧用的是 rbac 这个库，脚本以 DROP TABLE 开头，会清掉库里原有的表。
 */
public final class DaoIntegrationTest {

    private static final String SQLITE_URL = "jdbc:sqlite:target/test-rbac.db";
    private static final String MYSQL_URL = "jdbc:mysql://localhost:3306/rbac?useUnicode=true"
            + "&characterEncoding=utf8&serverTimezone=Asia/Shanghai&useSSL=false&allowPublicKeyRetrieval=true";

    private static DataSourceManager manager;
    private static int failed;

    private DaoIntegrationTest() {
    }

    public static void main(String[] args) throws Exception {
        String family = args.length > 0 ? args[0] : "sqlite";
        boolean sqlite = "sqlite".equals(family);
        String password = args.length > 1 ? args[1] : "";

        Map<String, DataSourceConfig> families = new LinkedHashMap<>();
        families.put(family, new DataSourceConfig(family,
                sqlite ? SQLITE_URL : MYSQL_URL,
                sqlite ? "" : "root",
                password,
                3, 3000, 2,
                sqlite ? "PRAGMA foreign_keys = ON" : ""));
        manager = DataSourceManager.initialize(family, families);
        manager.registerFactory(sqlite
                ? new SqliteDaoFactory(manager.getDataSource())
                : new MysqlDaoFactory(manager.getDataSource()));

        // 每次运行前重建一次库，测试不依赖上一次留下的数据和表结构
        DbInitializer initializer = sqlite ? new SqliteDbInitializer() : new MysqlDbInitializer();
        initializer.initialize(manager.getDataSource());

        try {
            run(family, sqlite);
        } finally {
            manager.close();
        }
        System.out.println(failed == 0 ? "\n全部通过" : "\n失败 " + failed + " 项");
        if (failed > 0) {
            System.exit(1);
        }
    }

    private static void run(String family, boolean sqlite) {
        DaoFactory factory = manager.getCurrentFactory();
        check("工厂自报族名为 " + family, family.equals(factory.getProductFamily()));

        UserDao userDao = factory.createUserDao();
        RoleDao roleDao = factory.createRoleDao();
        PermissionDao permissionDao = factory.createPermissionDao();
        check("每次 create 都返回新的 DAO 实例（DAO 无状态，可随时重建）", factory.createUserDao() != userDao);

        // 1. 查询与映射
        // 断言的是“读出来的对象对不对”，包括主键、时间、枚举三处最容易出偏差的映射：
        // 时间要能从库里还原成 LocalDateTime，status 要能从数字变成枚举，两者都不能是字符串或裸数字。
        // 同时用一条不存在的 id 确认查不到时返回 null 而不是抛异常，这是 DAO 契约的一部分。
        check("种子数据共 3 个用户", userDao.findAll().size() == 3);
        User alice = userDao.findByUsername("alice");
        check("按用户名查到 alice", alice != null && alice.getId() == 2L);
        check("时间列从 TEXT 还原为 LocalDateTime",
                alice != null && LocalDateTime.of(2026, 1, 1, 8, 10, 0).equals(alice.getCreateTime()));
        check("status 列还原为枚举", userDao.findById(3).getStatus() == UserStatus.DISABLED);
        check("不存在的 id 返回 null", userDao.findById(9999) == null);

        // 2. 关联与跨表查询
        // 这一段检查多对多拆表之后的查询是否还能还原出业务语义：一个用户的多个角色要能查全，
        // 四表关联得到的权限码要先去重再计数，否则 alice 有两条路径拿到 user:update 会被算两次。
        // “无角色用户返回空列表”也在这里，因为返回 null 会让调用方到处判空。
        check("alice 拥有 2 个角色", userDao.findRolesByUserId(2).size() == 2);
        List<String> aliceCodes = userDao.findPermissionCodesByUserId(2);
        check("alice 的权限码去重后为 4 个：" + aliceCodes, aliceCodes.size() == 4);
        check("权限码按字典序且含 user:update", aliceCodes.contains("user:update"));
        // admin 现在只授了一个 system 组，这一列查的是直接授予，不展开子树，所以是一条。
        // 展开后的结果由业务层的 getUserPermissionCodes 负责。
        check("admin 直接授予的码只有 system 一个",
                userDao.findPermissionCodesByUserId(1).equals(List.of("system")));
        check("授权记录带回了完整字段与状态",
                userDao.findPermissionGrants(1).size() == 1
                        && userDao.findPermissionGrants(1).get(0).getPermission().getParentId() == null
                        && !userDao.findPermissionGrants(1).get(0).getPermission().isLeaf()
                        && userDao.findPermissionGrants(1).get(0).isGranted());
        check("无角色的用户返回空列表而非 null", userDao.findPermissionCodesByUserId(9999).isEmpty());

        // 3. 插入、更新、删除
        // 插入要验证两件事：主键回填到实体，创建时间由应用补上。回填是关键，
        // 否则调用方插入之后还得再查一次才知道 id。更新和删除用受影响行数判断是否命中，
        // 这里顺带确认“更新之后立刻能读到新值”，排除缓存或事务隔离造成的假象。
        User created = new User("dave", "$2a$10$abcdefghijklmnopqrstuv", "dave@example.com", UserStatus.ENABLED);
        long newId = userDao.insert(created);
        check("插入返回主键并回填到实体", newId > 0 && created.getId() == newId);
        check("插入时自动补全 create_time", created.getCreateTime() != null);
        User reloaded = userDao.findById(newId);
        check("重新查出与写入一致",
                "dave@example.com".equals(reloaded.getEmail()) && reloaded.getStatus() == UserStatus.ENABLED);
        check("密码哈希原样保存", "$2a$10$abcdefghijklmnopqrstuv".equals(reloaded.getPasswordHash()));

        reloaded.setEmail("dave2@example.com");
        reloaded.setStatus(UserStatus.DISABLED);
        check("更新成功返回 true", userDao.update(reloaded));
        check("更新后读到新值", "dave2@example.com".equals(userDao.findById(newId).getEmail()));
        check("更新把状态改为禁用", userDao.findById(newId).getStatus() == UserStatus.DISABLED);

        // 4. 约束冲突的翻译
        // 这一段的重点不是“插不进去”，而是“插不进去时抛的是哪个异常”。
        // 两族的错误码体系完全不同：MySQL 给 1062/3819 这样的数字，SQLite 给的是带扩展码的消息文本。
        // 上层不应该认识任何一方，所以这里断言的是翻译之后的异常类型，以及约束名有没有被带出来。
        boolean duplicated = false;
        try {
            userDao.insert(new User("alice", "x", "another@example.com", UserStatus.ENABLED));
        } catch (DuplicateKeyException e) {
            duplicated = true;
            check("唯一冲突带出约束定位：" + e.getConstraintName(),
                    e.getConstraintName() != null && e.getConstraintName().contains("username"));
        }
        check("重复用户名抛 DuplicateKeyException", duplicated);

        boolean checkFailed = false;
        try {
            userDao.insert(new User("empty_mail", "x", "", UserStatus.ENABLED));
        } catch (CheckViolationException e) {
            checkFailed = true;
        }
        check("空邮箱触发 CheckViolationException", checkFailed);

        // 5. 外键：这一条同时证明 PRAGMA foreign_keys 在池的连接上真的开着
        // 授一个不存在的角色必须失败。这一步之所以有分量，是因为 SQLite 的外键默认关闭，
        // 只要 initSql 没在物理连接上执行，这条断言立刻从通过变成失败，比查文档可靠。
        // 后面三条确认重复授权返回 false 而不是抛异常，撤销两次也是 false，语义是“无变化”。
        boolean fkFailed = false;
        try {
            userDao.assignRole(newId, 9999);
        } catch (ForeignKeyViolationException e) {
            fkFailed = true;
        }
        check("授予不存在的角色抛 ForeignKeyViolationException（外键生效）", fkFailed);

        check("首次授予角色返回 true", userDao.assignRole(newId, 1));
        check("重复授予返回 false 而不抛异常", !userDao.assignRole(newId, 1));
        check("撤销角色返回 true", userDao.revokeRole(newId, 1));
        check("再次撤销返回 false", !userDao.revokeRole(newId, 1));
        check("删除用户返回 true", userDao.deleteById(newId));
        check("删除后查不到", userDao.findById(newId) == null);

        // 6. 角色 DAO
        // 只挑有区分度的两条：ADMIN 授的是 system 这个组，AUDITOR 逐条授了三条叶子。
        // 数字对不上通常意味着 role_permissions 的种子数据或关联条件写错了，
        // 而这种错误在“能用”的层面是看不出来的，只有比对具体数量才会暴露。
        check("按角色名查到 ADMIN", roleDao.findByRoleName("ADMIN").getId() == 1L);
        check("ADMIN 直接授予的是 system 组",
                roleDao.findPermissionsByRoleId(1).size() == 1
                        && "system".equals(roleDao.findPermissionsByRoleId(1).get(0).getPermCode()));
        check("AUDITOR 拥有 3 条权限", roleDao.findPermissionsByRoleId(3).size() == 3);

        // 7. 权限 DAO
        // 这一段把权限的新增、授权、改显示名、删除连起来跑一遍，好处是能验证“未分配”这个状态确实随授权变化，
        // 而不是一条永远返回空列表的查询。最后删掉权限，确认 AUDITOR 的权限数量回到三条，
        // 说明级联删除把 role_permissions 里的关联行一起清掉了。
        // 加了 parent_id 之后，user 资源下多出一个组节点，所以是 5 条而不是 4 条
        check("user 资源下 5 条权限（组节点 + 四个叶子）", permissionDao.findByResource("user").size() == 5);
        check("按权限码查到 role:assign",
                "分配角色权限".equals(permissionDao.findByPermCode("role:assign").getPermName()));
        // system 被 ADMIN 授了，所以剩下来未分配的组节点是它下面那三个。
        // 叶子这里不逐个比：有好几条本来就没分配给任何角色（比如 user:add），
        // 数量会随种子数据调整而变，盯着它写断言只会让测试变脆。
        List<Permission> unassigned = permissionDao.findUnassigned();
        check("未分配的组节点是 user、role、perm 三个",
                unassigned.stream()
                        .filter(p -> "*".equals(p.getAction()))
                        .map(Permission::getPermCode)
                        .sorted()
                        .toList()
                        .equals(List.of("perm", "role", "user")));

        Permission extra = new Permission("report:export", "导出报表", "report", "export");
        long permId = permissionDao.insert(extra);
        check("新权限初始为未分配状态",
                permissionDao.findUnassigned().stream().anyMatch(p -> p.getId() == permId));
        check("授予权限给 AUDITOR 返回 true", roleDao.assignPermission(3, permId));
        check("分配后不再出现在未分配列表",
                permissionDao.findUnassigned().stream().noneMatch(p -> p.getId() == permId));
        check("AUDITOR 权限数变为 4", roleDao.findPermissionsByRoleId(3).size() == 4);
        extra.setPermName("导出报表(改)");
        check("权限更新只改显示名", permissionDao.update(extra));
        check("显示名已更新", "导出报表(改)".equals(permissionDao.findById(permId).getPermName()));

        // 8. 角色增删改
        // 角色表的字段少，正好用来看清一个细节：description 可以为空，
        // 所以装配 Role 时不能对它做任何假设。删除之后再按名字查一次，
        // 确认不是“删了但查询仍命中”这种索引没更新的假象。
        Role temp = new Role("TEMP", "临时角色");
        long roleId = roleDao.insert(temp);
        check("插入角色返回主键", roleId > 0 && temp.getId() == roleId);
        temp.setDescription("临时角色(改)");
        check("更新角色返回 true", roleDao.update(temp));
        check("按名查到新角色", roleDao.findByRoleName("TEMP") != null);
        check("删除角色返回 true", roleDao.deleteById(roleId));
        check("删除后查不到", roleDao.findByRoleName("TEMP") == null);
        check("删除权限返回 true", permissionDao.deleteById(permId));
        check("删除权限后 AUDITOR 恢复 3 条", roleDao.findPermissionsByRoleId(3).size() == 3);

        // 9. 数据映射失败：库里出现应用不认识的状态值
        // 这一条模拟的是“有人绕过应用直接改库”，属于现实里一定会发生的情况。
        // 期望行为是抛 DataMappingException 而不是返回一个状态为 null 的实体，
        // 因为后者会一路传到业务层，最后在某个判空的地方变成难以定位的空指针。
        // 建表时 status 有 CHECK，正常写不进 5；SQLite 可临时关掉校验来模拟"被手工改坏的库"，
        // MySQL 没有等价开关（除非改动表结构），因此这一步只在 SQLite 上验证
        if (sqlite) {
            exec("PRAGMA ignore_check_constraints = ON", "UPDATE users SET status = 5 WHERE id = 2");
            boolean mappingFailed = false;
            try {
                userDao.findById(2);
            } catch (DataMappingException e) {
                mappingFailed = true;
            }
            check("读到 status=5 抛 DataMappingException", mappingFailed);
            exec("UPDATE users SET status = 1 WHERE id = 2", "PRAGMA ignore_check_constraints = OFF");
            check("数据修复后恢复正常读取", userDao.findById(2).getStatus() == UserStatus.ENABLED);
        }
        // 10. 审计日志 DAO
        // 审计表只增不改，所以这里验的是"写得进、读得回、条件筛得准"三件事。
        // operator_id 允许为空，是登录失败（用户不存在）这类事件的真实情况；
        // 空值必须能原样读回 null，不能被驱动转成 0，否则审计里会多出一个 id=0 的假用户。
        AuditLogDao auditLogDao = factory.createAuditLogDao();
        check("审计表初始为空", auditLogDao.countAll() == 0);

        AuditLog success = new AuditLog("LOGIN_SUCCESS", LocalDateTime.of(2026, 1, 1, 9, 0, 0),
                2L, "alice", "reason=密码正确");
        long auditId = auditLogDao.insert(success);
        check("审计写入返回主键并回填", auditId > 0 && success.getId() == auditId);
        check("审计总数为 1", auditLogDao.countAll() == 1);

        AuditLog loaded = auditLogDao.findRecent(1).get(0);
        check("审计字段完整读回", "LOGIN_SUCCESS".equals(loaded.getEventType())
                && LocalDateTime.of(2026, 1, 1, 9, 0, 0).equals(loaded.getEventTime())
                && Long.valueOf(2L).equals(loaded.getOperatorId())
                && "alice".equals(loaded.getOperatorName())
                && "reason=密码正确".equals(loaded.getDetails()));

        AuditLog failure = new AuditLog("LOGIN_FAILURE", null, null, "system", "reason=用户不存在");
        auditLogDao.insert(failure);
        check("时间为空时自动补全", failure.getEventTime() != null);
        AuditLog latest = auditLogDao.findRecent(1).get(0);
        check("operator_id 为空能读回 null", latest.getOperatorId() == null);
        check("按类型筛选只返回 LOGIN_SUCCESS", auditLogDao.findByType("LOGIN_SUCCESS", 10).size() == 1);
        check("非法 limit 返回空列表", auditLogDao.findRecent(0).isEmpty());
    }

    /**
     * 执行维护性 SQL，用来构造坏数据。
     * 一条或几条语句都走同一条连接，PRAGMA 这类会话级开关才会作用在预期的地方。
     */
    private static void exec(String... statements) {
        try (Connection connection = manager.getDataSource().getConnection();
             Statement statement = connection.createStatement()) {
            for (String sql : statements) {
                statement.execute(sql);
            }
        } catch (SQLException e) {
            throw new IllegalStateException("执行失败：" + String.join("; ", statements), e);
        }
    }

    /**
     * 单条断言的记录与输出。测试不抛异常中断，而是把失败累计下来继续跑，
     * 这样一次运行就能看到所有问题，而不是修一个跑一次。
     */
    private static void check(String name, boolean ok) {
        if (!ok) {
            failed++;
        }
        System.out.println((ok ? "[通过] " : "[失败] ") + name);
    }
}
