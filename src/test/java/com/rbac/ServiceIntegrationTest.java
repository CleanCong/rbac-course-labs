package com.rbac;

import com.rbac.dao.PermissionDao;
import com.rbac.dao.RoleDao;
import com.rbac.dao.UserDao;
import com.rbac.ds.DataSourceConfig;
import com.rbac.ds.DataSourceManager;
import com.rbac.factory.DaoFactory;
import com.rbac.factory.MysqlDaoFactory;
import com.rbac.factory.SqliteDaoFactory;
import com.rbac.init.DbInitializer;
import com.rbac.init.MysqlDbInitializer;
import com.rbac.init.SqliteDbInitializer;
import com.rbac.model.Permission;
import com.rbac.model.Role;
import com.rbac.model.User;
import com.rbac.pattern.composite.PermissionComponent;
import com.rbac.pattern.observer.BusinessEventSubject;
import com.rbac.service.PermissionService;
import com.rbac.service.RoleService;
import com.rbac.service.UserService;
import com.rbac.service.exception.BusinessException;
import com.rbac.service.exception.PermissionDeniedException;
import com.rbac.service.exception.RoleNotFoundException;
import com.rbac.service.exception.UserNotFoundException;
import com.rbac.service.impl.PermissionServiceImpl;
import com.rbac.service.impl.RoleServiceImpl;
import com.rbac.service.impl.UserServiceImpl;
import com.rbac.tx.TransactionContext;
import com.rbac.tx.TransactionTemplate;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 业务层的集成测试。
 *
 * 用法：ServiceIntegrationTest [sqlite|mysql] [密码]，不传参默认 sqlite。
 * 与 DaoIntegrationTest 一样，开始前会重建表结构与种子数据，可以直接反复运行。
 *
 * 这里刻意不走 JUnit：整个项目没有测试框架依赖，三个验证程序都是带 main 的类，
 * 输出一屏就能看完成没成，交作业时不必再解释怎么配 IDE 的测试运行器。
 */
public final class ServiceIntegrationTest {

    private static final String SQLITE_URL = "jdbc:sqlite:target/test-service.db";
    private static final String MYSQL_URL = "jdbc:mysql://localhost:3306/rbac?useUnicode=true"
            + "&characterEncoding=utf8&serverTimezone=Asia/Shanghai&useSSL=false&allowPublicKeyRetrieval=true";

    /** 演示账号，种子数据里没有，避免撞名。 */
    private static final String USERNAME = "grace";
    private static final String PASSWORD = "Passw0rd!";
    private static final String ROLE_NAME = "TEST_LEAD";

    private static DataSourceManager manager;
    private static int failed;
    private static int passed;

    private ServiceIntegrationTest() {
    }

    /**
     * 入口：装配数据源、重建库、依次跑各分组，最后按失败数决定退出码。
     *
     * 族名从命令行来，与 DaoIntegrationTest 的用法保持一致。这样同一份断言既能在 SQLite 上跑，
     * 也能在 MySQL 上跑，两边结果相同才说明差异真的被吸收在 DAO 层里了。
     */
    public static void main(String[] args) {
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

        DbInitializer initializer = sqlite ? new SqliteDbInitializer() : new MysqlDbInitializer();
        initializer.initialize(manager.getDataSource());

        try {
            run(family);
        } finally {
            manager.close();
        }
        System.out.println();
        System.out.println(failed == 0
                ? "全部通过：" + passed + " 项"
                : "通过 " + passed + " 项，失败 " + failed + " 项");
        if (failed > 0) {
            System.exit(1);
        }
    }

    /**
     * 按业务分组依次执行。组与组之间有依赖，顺序不能随意调整。
     *
     * 权限计算依赖前面建好的角色与分配关系，删除与级联放在最后，
     * 因为它会把本次注册的用户删掉。顺序一变，后面的断言就拿不到数据了。
     */
    private static void run(String family) {
        DaoFactory factory = manager.getCurrentFactory();
        UserDao userDao = factory.createUserDao();
        RoleDao roleDao = factory.createRoleDao();
        PermissionDao permissionDao = factory.createPermissionDao();

        PermissionService permissionService = new PermissionServiceImpl(permissionDao);
        TransactionTemplate template = new TransactionTemplate(manager.getDataSource());
        // 这一组测试不关心事件，传一个没有监听器的主题即可；事件照常发，没人接收
        BusinessEventSubject subject = new BusinessEventSubject();
        RoleService roleService = new RoleServiceImpl(roleDao, permissionService, template, subject);
        UserService userService = new UserServiceImpl(userDao, roleDao, permissionService, template, subject);

        System.out.println("=== 业务层集成测试（" + family + "）===");
        User user = registerAndLogin(userService);
        statusManagement(userService, user);
        Role role = roleCrud(roleService);
        assignPermissions(roleService, permissionService, role);
        assignRoles(userService, role);
        calculatePermissions(userService, roleService, user, role);
        permissionTree(permissionService);
        paging(userService, roleService);
        transaction(roleService, roleDao, role);
        permissionCrud(permissionService);
        clearUser(userService, user);
    }

    /**
     * 注册与登录：正常路径、重名、格式、错误口令、不存在的用户。
     *
     * 这一段顺带验证了“校验落在哪一层”：格式问题由 Validators 拦下，不查库；
     * 重名要查库所以由业务层判断。两者抛的都是 BusinessException，靠消息区分是哪一步。
     */
    private static User registerAndLogin(UserService userService) {
        section("注册与登录");

        User draft = User.forRegistration(USERNAME, PASSWORD, USERNAME + "@example.com");
        User created = userService.register(draft);
        check("注册返回主键", created.getId() != null && created.getId() > 0);
        check("注册后默认启用", created.isEnabled());
        check("库里存的是哈希而不是明文", !PASSWORD.equals(created.getPasswordHash()));
        check("哈希带 bcrypt 前缀", created.getPasswordHash().startsWith("$2a$"));
        check("明文口令已被清空", created.getPlainPassword() == null);

        check("正确口令登录成功", USERNAME.equals(userService.login(USERNAME, PASSWORD).getUsername()));
        expect(BusinessException.class, "错误口令被拒绝",
                () -> userService.login(USERNAME, "WrongPass1!"));
        expect(UserNotFoundException.class, "不存在的用户被拒绝",
                () -> userService.login("nobody", PASSWORD));
        expect(BusinessException.class, "重复用户名被拒绝",
                () -> userService.register(User.forRegistration(USERNAME, PASSWORD, "other@example.com")));
        expect(BusinessException.class, "非法用户名被拒绝",
                () -> userService.register(User.forRegistration("a b", PASSWORD, "x@example.com")));
        expect(BusinessException.class, "非法邮箱被拒绝",
                () -> userService.register(User.forRegistration("valid_name", PASSWORD, "not-an-email")));
        expect(BusinessException.class, "过短的口令被拒绝",
                () -> userService.register(User.forRegistration("short_pwd", "123", "s@example.com")));

        check("按主键能查回注册的用户", userService.findById(created.getId()).getUsername().equals(USERNAME));
        expect(UserNotFoundException.class, "查不存在的用户抛 UserNotFoundException",
                () -> userService.findById(999999L));
        expect(BusinessException.class, "主键为 0 被拒绝", () -> userService.findById(0L));
        return created;
    }

    /**
     * 状态管理：禁用、启用、幂等。
     *
     * 特意测了“改资料时没给新口令”这条路径。如果实现里把口令字段一律覆盖，
     * 这里就会变成密码被清空，用户下次登不上，而且整个过程不会报任何异常。
     */
    private static void statusManagement(UserService userService, User user) {
        section("用户状态管理");

        userService.disableUser(user.getId());
        check("禁用后状态为禁用", !userService.findById(user.getId()).isEnabled());
        expect(BusinessException.class, "禁用后无法登录",
                () -> userService.login(USERNAME, PASSWORD));

        userService.disableUser(user.getId());
        check("重复禁用是幂等的", !userService.findById(user.getId()).isEnabled());

        userService.enableUser(user.getId());
        check("启用后可以登录", userService.login(USERNAME, PASSWORD).isEnabled());
        expect(UserNotFoundException.class, "禁用不存在的用户抛异常",
                () -> userService.disableUser(999999L));

        // 改资料时没给新口令，原口令必须还能用
        User patch = userService.findById(user.getId());
        patch.setEmail("grace.new@example.com");
        userService.updateUser(patch);
        check("改邮箱后原口令仍可登录", userService.login(USERNAME, PASSWORD) != null);
        check("邮箱确实改了", "grace.new@example.com".equals(userService.findById(user.getId()).getEmail()));

        // 给了新口令就应当换成新的，旧的失效
        User withNewPassword = userService.findById(user.getId());
        withNewPassword.setPlainPassword("NewPassw0rd!");
        userService.updateUser(withNewPassword);
        check("新口令可以登录", userService.login(USERNAME, "NewPassw0rd!") != null);
        expect(BusinessException.class, "旧口令失效", () -> userService.login(USERNAME, PASSWORD));

        // 改回原口令，后面的测试还要用
        User back = userService.findById(user.getId());
        back.setPlainPassword(PASSWORD);
        userService.updateUser(back);
    }

    /**
     * 角色的增删改查与状态。
     *
     * 删除用的是临时建的角色，不是后面要用的那个。测试之间本来就有依赖，
     * 再删掉公用数据，后面的断言会莫名其妙地失败，这种问题排查起来很费时间。
     */
    private static Role roleCrud(RoleService roleService) {
        section("角色管理");

        Role role = roleService.createRole(new Role(ROLE_NAME, "测试组负责人"));
        check("创建角色返回主键", role.getId() != null && role.getId() > 0);
        check("新建角色默认启用", role.isEnabled());
        expect(BusinessException.class, "角色名重复被拒绝",
                () -> roleService.createRole(new Role(ROLE_NAME, "重复")));
        expect(BusinessException.class, "空角色名被拒绝",
                () -> roleService.createRole(new Role("  ", "无名字")));

        check("按主键查得到", roleService.findById(role.getId()).getRoleName().equals(ROLE_NAME));
        check("按名称查得到", roleService.findByRoleName(ROLE_NAME) != null);
        check("按名称查不存在返回 null", roleService.findByRoleName("NOT_EXIST") == null);
        check("全量查询包含种子角色", roleService.findAll().size() >= 4);

        Role renamed = roleService.findById(role.getId());
        renamed.setRoleName(ROLE_NAME + "_V2");
        renamed.setDescription("改过名的角色");
        roleService.updateRole(renamed);
        check("改名生效", roleService.findById(role.getId()).getRoleName().equals(ROLE_NAME + "_V2"));

        roleService.disableRole(role.getId());
        check("禁用角色后状态为禁用", !roleService.findById(role.getId()).isEnabled());
        roleService.enableRole(role.getId());
        check("启用角色后状态为启用", roleService.findById(role.getId()).isEnabled());

        expect(RoleNotFoundException.class, "查不存在的角色抛 RoleNotFoundException",
                () -> roleService.findById(999999L));
        expect(BusinessException.class, "删除不存在的角色抛异常",
                () -> roleService.deleteRole(999999L));

        // 建一个临时角色用来验证删除，不影响后面用的那个
        Role temp = roleService.createRole(new Role("TEMP_DELETE", "临时角色"));
        long tempId = temp.getId();
        roleService.deleteRole(tempId);
        expect(RoleNotFoundException.class, "删除后查不到", () -> roleService.findById(tempId));
        return role;
    }

    /**
     * 角色与权限的分配：整体替换、清空、非法 id。
     *
     * “整体替换”是重点：先分配三条再分配一条，如果实现写成了追加，结果会是四条，
     * 断言立刻能发现。清空用空列表表达，不需要再单独提供一个方法。
     */
    private static void assignPermissions(RoleService roleService, PermissionService permissionService, Role role) {
        section("角色-权限分配");

        List<Long> three = pickPermissions(permissionService, "user:read", "user:add", "role:read");
        roleService.assignPermissionsToRole(role.getId(), three);
        check("分配后为 3 条", roleService.getRolePermissions(role.getId()).size() == 3);
        check("权限码正确", codesOf(roleService.getRolePermissions(role.getId()))
                .equals(List.of("user:read", "user:add", "role:read")));

        List<Long> one = pickPermissions(permissionService, "user:read");
        roleService.assignPermissionsToRole(role.getId(), one);
        check("重新分配是整体替换而非追加", roleService.getRolePermissions(role.getId()).size() == 1);

        roleService.assignPermissionsToRole(role.getId(), List.of());
        check("传空列表可清空权限", roleService.getRolePermissions(role.getId()).isEmpty());

        expect(PermissionDeniedException.class, "分配不存在的权限被拒绝",
                () -> roleService.assignPermissionsToRole(role.getId(), List.of(999999L)));
        expect(RoleNotFoundException.class, "给不存在的角色分配权限被拒绝",
                () -> roleService.assignPermissionsToRole(999999L, one));

        // 恢复正常的三条，后面的权限计算依赖它
        roleService.assignPermissionsToRole(role.getId(), three);
        check("恢复后为 3 条", roleService.getRolePermissions(role.getId()).size() == 3);
    }

    /**
     * 用户与角色的分配。
     *
     * 与角色权限分配对称，都是整体替换。这里额外覆盖了两种“对象不存在”，
     * 用户不存在和角色不存在抛的是不同异常，上层据此给的提示也不一样。
     */
    private static void assignRoles(UserService userService, Role role) {
        section("用户-角色分配");

        User user = userService.login(USERNAME, PASSWORD);
        userService.assignRolesToUser(user.getId(), List.of(role.getId()));
        check("用户有 1 个角色", userService.getUserRoles(user.getId()).size() == 1);

        userService.assignRolesToUser(user.getId(), List.of());
        check("传空列表可收回全部角色", userService.getUserRoles(user.getId()).isEmpty());

        userService.assignRolesToUser(user.getId(), List.of(role.getId()));
        check("重新分配后又有 1 个角色", userService.getUserRoles(user.getId()).size() == 1);
        check("角色名对得上", role.getId().equals(userService.getUserRoles(user.getId()).get(0).getId()));

        expect(RoleNotFoundException.class, "分配不存在的角色被拒绝",
                () -> userService.assignRolesToUser(user.getId(), List.of(999999L)));
        expect(UserNotFoundException.class, "给不存在的用户分配角色被拒绝",
                () -> userService.assignRolesToUser(999999L, List.of(role.getId())));
    }

    /**
     * 权限计算：跨角色去重、父节点继承、禁用角色不贡献权限。
     *
     * 三条断言对应三件事：叶子权限要算得出来、父节点要沿链补上、禁用角色不能再生效。
     * 最后一条最容易漏，因为 JOIN 写少了的时候，只要数据都是启用的就看不出问题。
     */
    private static void calculatePermissions(UserService userService, RoleService roleService,
                                             User user, Role role) {
        section("权限计算");

        Set<String> codes = userService.getUserPermissionCodes(user.getId());
        check("包含三个叶子权限", codes.containsAll(List.of("user:read", "user:add", "role:read")));
        check("继承出父节点 user", codes.contains("user"));
        check("继承出父节点 role", codes.contains("role"));
        // 向上补祖先是一路走到根的，所以 system 也在里面。它代表“系统管理”这一层入口，
        // 前端渲染菜单时要用；它与向下展开的授权语义不同，这里只验证路径完整。
        check("一直补到根节点 system", codes.contains("system"));
        check("总数为 6（3 叶子 + 2 资源组 + 1 根）", codes.size() == 6);

        roleService.disableRole(role.getId());
        check("角色禁用后不再贡献权限", userService.getUserPermissionCodes(user.getId()).isEmpty());
        roleService.enableRole(role.getId());
        check("角色启用后权限恢复", userService.getUserPermissionCodes(user.getId()).size() == 6);

        // 再挂一个种子角色，验证多角色之间的权限会去重合并
        Role admin = roleService.findByRoleName("ADMIN");
        List<Role> both = new ArrayList<>();
        both.add(roleService.findById(role.getId()));
        both.add(admin);
        List<Long> bothIds = new ArrayList<>();
        for (Role each : both) {
            bothIds.add(each.getId());
        }
        userService.assignRolesToUser(user.getId(), bothIds);
        Set<String> merged = userService.getUserPermissionCodes(user.getId());
        check("两个角色的权限会合并", merged.size() > 5);
        check("合并后仍然去重", merged.size() == merged.stream().distinct().count());

        // 回到单角色，后续断言依赖这个状态
        userService.assignRolesToUser(user.getId(), List.of(role.getId()));
    }

    /**
     * 权限树：节点数、分组、叶子、不存在的码。
     *
     * 节点数按“1 根 + 3 资源 + 9 权限”算，正好是种子数据的总和。
     * 这个数字写死是有意的：将来权限表加了行却忘了更新断言，这里会先报出来。
     */
    private static void permissionTree(PermissionService permissionService) {
        section("权限树");

        PermissionComponent root = permissionService.buildPermissionTree();
        check("节点总数为 15（1 根 + 3 资源组 + 11 叶子）", root.collectCodes().size() == 15);
        // 根节点现在是数据里真实存在的 system，不再是内存里拼出来的虚拟 root
        check("根节点标识为 system", "system".equals(root.getPermCode()));
        check("能校验到叶子 user:add", permissionService.checkPermission("user:add", root));
        check("能校验到分组 user", permissionService.checkPermission("user", root));
        check("不存在的权限码返回 false", !permissionService.checkPermission("user:drop", root));
        check("null 权限码返回 false", !permissionService.checkPermission(null, root));
        check("收集到的码包含全部叶子",
                root.collectCodes().containsAll(List.of("user:read", "role:add", "perm:assign")));

        // 每次构建都应当是新的树，避免上次的结果被缓存下来
        PermissionComponent rebuilt = permissionService.buildPermissionTree();
        check("重复构建的节点数一致", rebuilt.collectCodes().size() == root.collectCodes().size());
        check("两次构建是不同的对象", rebuilt != root);
    }

    /**
     * 分页与关键字查询。
     *
     * 重点在两处转义：搜百分号和下划线都不该当成通配符。不转义的话，
     * 用户输入一个百分号就会把整张表拉出来，看起来像是“查询条件没生效”。
     */
    private static void paging(UserService userService, RoleService roleService) {
        section("分页与关键字查询");

        List<User> first = userService.findUsersByCondition(null, 1, 2);
        check("第一页返回 2 条", first.size() == 2);
        List<User> second = userService.findUsersByCondition(null, 2, 2);
        check("第二页与第一页不重叠", second.stream().noneMatch(first::contains));
        check("用户总数为 4（种子 3 + 本次注册 1）", userService.countUsersByCondition(null) == 4);

        check("按用户名关键字能查到", userService.findUsersByCondition("grace", 1, 10).size() == 1);
        check("按邮箱关键字能查到", !userService.findUsersByCondition("example.com", 1, 10).isEmpty());
        check("查不到时返回空列表", userService.findUsersByCondition("zzz_nobody", 1, 10).isEmpty());
        check("百分号被转义，不作为通配符", userService.findUsersByCondition("%", 1, 10).isEmpty());
        check("下划线被转义，不作为单字符通配", userService.findUsersByCondition("_", 1, 10).isEmpty());

        expect(BusinessException.class, "页码 0 被拒绝", () -> userService.findUsersByCondition(null, 0, 10));
        expect(BusinessException.class, "每页 0 条被拒绝", () -> userService.findUsersByCondition(null, 1, 0));
        expect(BusinessException.class, "每页超过 200 条被拒绝",
                () -> userService.findUsersByCondition(null, 1, 201));

        List<Role> roles = roleService.findRolesByCondition(null, 1, 2);
        check("角色分页返回 2 条", roles.size() == 2);
        check("角色总数至少为 4", roleService.countRolesByCondition(null) >= 4);
        check("角色按关键字能查到", roleService.findRolesByCondition("TEST_LEAD", 1, 10).size() == 1);
    }

    /**
     * 事务：上下文绑定、回滚、提交。
     *
     * 回滚用例是这里最值得看的一条：在事务里删掉角色的全部权限、插一条新的、
     * 然后人为抛异常，断言权限条数回到原值。没有事务的话，删完就真的没了。
     */
    private static void transaction(RoleService roleService, RoleDao roleDao, Role role) {
        section("事务边界");

        TransactionTemplate template = new TransactionTemplate(manager.getDataSource());
        boolean[] inTx = {false};
        template.run(() -> inTx[0] = TransactionContext.inTransaction());
        check("事务内上下文已绑定", inTx[0]);
        check("事务结束后上下文已清理", !TransactionContext.inTransaction());

        int before = roleService.getRolePermissions(role.getId()).size();
        boolean thrown = false;
        try {
            template.run(() -> {
                roleDao.deletePermissionsByRoleId(role.getId());
                roleDao.assignPermission(role.getId(), 1L);
                throw new IllegalStateException("人为制造的失败");
            });
        } catch (IllegalStateException e) {
            thrown = true;
        }
        check("事务内的异常被原样抛出", thrown);
        check("清空动作已回滚", roleService.getRolePermissions(role.getId()).size() == before);

        // 提交路径：清空后只写一条，应当真的只剩一条
        template.run(() -> {
            roleDao.deletePermissionsByRoleId(role.getId());
            roleDao.assignPermission(role.getId(), 1L);
        });
        check("事务提交后只剩 1 条", roleService.getRolePermissions(role.getId()).size() == 1);

        // 恢复三条，后面的清理步骤还要用
        PermissionService permissionService = new PermissionServiceImpl(manager.getCurrentFactory().createPermissionDao());
        roleService.assignPermissionsToRole(role.getId(),
                pickPermissions(permissionService, "user:read", "user:add", "role:read"));
    }

    /**
     * 权限本身的 CRUD 与一致性校验。
     *
     * 新权限用的是 report:read 这组码，与种子数据里的九个不冲突。
     * 校验权限码必须等于 resource 加 action，是为了防止库里出现
     * “码叫 A、维度却是 B”这种自相矛盾的行——权限判定只认码，按资源筛选又只看维度。
     */
    private static void permissionCrud(PermissionService permissionService) {
        section("权限管理");

        Permission created = permissionService.createPermission(
                new Permission("report:read", "查看报表", "report", "read"));
        check("创建权限返回主键", created.getId() != null && created.getId() > 0);
        check("按权限码能查到", permissionService.findByPermCode("report:read") != null);

        expect(BusinessException.class, "权限码与资源动作不一致被拒绝",
                () -> permissionService.createPermission(
                        new Permission("report:write", "写报表", "report", "read")));
        expect(BusinessException.class, "权限码重复被拒绝",
                () -> permissionService.createPermission(
                        new Permission("report:read", "重复的", "report", "read")));

        Permission renamed = permissionService.findById(created.getId());
        renamed.setPermName("查看报表（改）");
        permissionService.updatePermission(renamed);
        check("显示名可以修改", "查看报表（改）".equals(
                permissionService.findById(created.getId()).getPermName()));

        permissionService.deletePermission(created.getId());
        check("删除后查不到", permissionService.findByPermCode("report:read") == null);
        expect(BusinessException.class, "删除不存在的权限抛异常",
                () -> permissionService.deletePermission(999999L));
        expect(BusinessException.class, "查询不存在的权限抛异常",
                () -> permissionService.findById(999999L));
    }

    /**
     * 清理：删掉本次注册的用户，确认级联删除把角色绑定一起带走了。
     *
     * 这一条同时验证了两族的外键行为是否一致：MySQL 默认开外键，
     * SQLite 要靠连接上的 PRAGMA，如果那个开关没生效，这里会留下孤儿记录。
     */
    private static void clearUser(UserService userService, User user) {
        section("删除与级联");

        UserDao userDao = manager.getCurrentFactory().createUserDao();
        check("删除用户成功", userDao.deleteById(user.getId()));
        expect(UserNotFoundException.class, "删除后查不到", () -> userService.findById(user.getId()));
        check("用户的角色绑定已级联删除", userDao.findRolesByUserId(user.getId()).isEmpty());
    }

    /** 按权限码取主键，顺序与传入顺序一致。 */
    private static List<Long> pickPermissions(PermissionService permissionService, String... codes) {
        Map<String, Long> byCode = new LinkedHashMap<>();
        for (Permission permission : permissionService.findAll()) {
            byCode.put(permission.getPermCode(), permission.getId());
        }
        List<Long> ids = new ArrayList<>();
        for (String code : codes) {
            Long id = byCode.get(code);
            if (id == null) {
                throw new IllegalStateException("种子数据里没有权限：" + code);
            }
            ids.add(id);
        }
        return ids;
    }

    /** 取权限码列表，保持传入顺序。 */
    private static List<String> codesOf(List<Permission> permissions) {
        List<String> codes = new ArrayList<>();
        for (Permission permission : permissions) {
            codes.add(permission.getPermCode());
        }
        return codes;
    }

    /** 打印分组标题。 */
    private static void section(String name) {
        System.out.println();
        System.out.println("--- " + name + " ---");
    }

    /** 记录一项断言。 */
    private static void check(String name, boolean ok) {
        System.out.println((ok ? "  [通过] " : "  [失败] ") + name);
        if (ok) {
            passed++;
        } else {
            failed++;
        }
    }

    /** 断言某段代码抛出了指定类型的业务异常，否则记为失败。 */
    private static void expect(Class<? extends BusinessException> type, String name, Runnable action) {
        try {
            action.run();
            check(name + "（实际未抛出异常）", false);
        } catch (BusinessException e) {
            boolean matched = type.isInstance(e);
            System.out.println((matched ? "  [通过] " : "  [失败] ") + name
                    + (matched ? "（" + e.getClass().getSimpleName() + "）"
                    : "（抛的是 " + e.getClass().getSimpleName() + "，期望 " + type.getSimpleName() + "）"));
            if (matched) {
                passed++;
            } else {
                failed++;
            }
        }
    }
}
