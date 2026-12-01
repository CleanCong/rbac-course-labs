package com.rbac.demo;

import com.rbac.dao.PermissionDao;
import com.rbac.dao.RoleDao;
import com.rbac.model.Permission;
import com.rbac.model.Role;
import com.rbac.model.User;
import com.rbac.pattern.composite.PermissionComponent;
import com.rbac.service.PermissionService;
import com.rbac.service.RoleService;
import com.rbac.service.UserService;
import com.rbac.service.exception.BusinessException;
import com.rbac.service.exception.PermissionDeniedException;
import com.rbac.service.exception.RoleNotFoundException;
import com.rbac.service.exception.UserNotFoundException;
import com.rbac.tx.TransactionTemplate;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 实验三的客户端演示。
 *
 * 按五步任务的要求分成三段：成功路径走一遍业务主干（注册 → 登录 → 建角色 → 分配 →
 * 算权限 → 建树校验 → 分页），失败路径集中触发各类拒绝（四类业务异常各出现一次），
 * 事务段单独验证“先清空再写入”中途失败时能不能回滚。
 *
 * 与实验一的 DemoMain 分工不同：那个证明“同一段代码能跑在两个库上、结果一致”，
 * 这个证明“业务规则本身是对的”。每一行都以 [通过] 或 [失败] 开头，最后按失败数量决定退出码，
 * 因此它既是演示，也能当回归用。
 */
public final class BusinessClient {

    /** 演示用账号。种子数据里已有 alice、bob、carol，这里另起一个，避免和初始数据撞名。 */
    private static final String NEW_USERNAME = "frank";
    /** 演示用角色名。 */
    private static final String NEW_ROLE_NAME = "QA_LEAD";
    /** 演示用明文口令，只在本进程内使用，不打印也不落库。 */
    private static final String RAW_PASSWORD = "Passw0rd!";

    /** 装配结果，提供当前族的工厂、服务与数据源。 */
    private final Assembly assembly;
    /** 失败计数，决定退出码。 */
    private int failures;

    /** 只有一个装配好的实例才有意义，因此构造器不公开。 */
    private BusinessClient(Assembly assembly) {
        this.assembly = assembly;
    }

    /** 程序入口。命令行第一个参数可以指定族名，写法与 DemoMain 一致。 */
    public static void main(String[] args) {
        if (args.length > 0 && args[0] != null && !args[0].trim().isEmpty()) {
            System.setProperty("db.current", args[0].trim());
        }
        Assembly assembly;
        try {
            assembly = Assembly.bootstrap();
        } catch (RuntimeException e) {
            System.out.println("启动失败：" + e.getMessage());
            System.out.println();
            System.out.println("可以先用 SQLite 跑，它不需要安装任何数据库：");
            System.out.println("  java -cp \"target/classes;target/lib/*\" com.rbac.demo.BusinessClient sqlite");
            System.exit(1);
            return;
        }
        int code;
        try {
            code = new BusinessClient(assembly).run();
        } catch (RuntimeException e) {
            System.out.println("运行失败：" + e);
            code = 1;
        } finally {
            assembly.close();
        }
        System.exit(code);
    }

    /**
     * 依次走完三段，返回 0 表示全部通过。
     *
     * 开头先重建表结构，所以这个程序可以反复运行，上一次留下的数据不会影响这一次。
     * 三段之间是有状态的：成功路径建的用户和角色，失败路径要拿它们去触发拒绝，
     * 事务段又要用那个角色验证回滚。因此三段的顺序不能调换。
     */
    private int run() {
        System.out.println("=== 实验三 业务逻辑层演示 ===");
        System.out.println("  当前族：" + assembly.currentFamily());
        System.out.println("  工厂  ：" + assembly.currentFactory().getClass().getName());

        // 每次运行都重建表结构，保证从同一份种子数据出发，演示可以反复跑
        assembly.resetSchema();

        PermissionService permissionService = assembly.permissionService();
        RoleService roleService = assembly.roleService();
        UserService userService = assembly.userService();

        successPath(userService, roleService, permissionService);
        failurePath(userService, roleService, permissionService);
        transactionPath(roleService);

        System.out.println();
        if (failures == 0) {
            System.out.println("全部通过：成功路径已走完，失败路径全部被正确拒绝，事务回滚有效");
            return 0;
        }
        System.out.println("共 " + failures + " 项失败，请查看上面的 [失败] 行");
        return 1;
    }

    // ---------------------------------------------------------------- 成功路径

    /**
     * 成功路径：从注册到权限校验，每一步都应当通过。
     *
     * 顺序照着手册 3.4 的 Client 走，只是把“演示”改成了“演示 + 断言”：
     * 光打印看不出对错，加了判断才能在改动之后立刻知道有没有破坏原有行为。
     */
    private void successPath(UserService userService, RoleService roleService,
                             PermissionService permissionService) {
        title("一、成功路径");

        register(userService);
        login(userService);
        Role role = createRoleAndAssignPermissions(roleService, permissionService);
        assignRole(userService, role);
        calculatePermissions(userService, roleService, permissionService);
        buildTree(permissionService);
        paging(userService);
    }

    /** 注册：用户名唯一、口令加盐哈希、默认启用。 */
    private void register(UserService userService) {
        System.out.println();
        System.out.println("  1. 用户注册");
        User created = userService.register(
                User.forRegistration(NEW_USERNAME, RAW_PASSWORD, NEW_USERNAME + "@example.com"));

        check("返回主键", created.getId() != null && created.getId() > 0);
        check("默认状态为启用", created.isEnabled());
        check("库里不存明文", !RAW_PASSWORD.equals(created.getPasswordHash()));
        check("哈希带 bcrypt 前缀与盐", created.getPasswordHash().startsWith("$2a$10$"));
        check("明文口令已从实体上清空", created.getPlainPassword() == null);
        value("主键", created.getId());
        value("哈希前 7 位", created.getPasswordHash().substring(0, 7));
    }

    /**
     * 登录：口令比对与状态校验。
     *
     * 这里只走成功的那一次。失败的情况集中在第二段，避免同一个方法里
     * 成功和失败交替出现，读的时候要来回切换判断。
     */
    private void login(UserService userService) {
        System.out.println();
        System.out.println("  2. 登录认证");
        User logged = userService.login(NEW_USERNAME, RAW_PASSWORD);
        check("正确口令登录成功", NEW_USERNAME.equals(logged.getUsername()));
        check("返回的实体状态为启用", logged.isEnabled());
    }

    /** 建角色并把权限挂上去，顺带验证“重新分配是整体替换”。 */
    private Role createRoleAndAssignPermissions(RoleService roleService, PermissionService permissionService) {
        System.out.println();
        System.out.println("  3. 角色创建与权限分配");
        Role role = roleService.createRole(new Role(NEW_ROLE_NAME, "测试组负责人，可维护用户"));
        check("角色带主键", role.getId() != null && role.getId() > 0);
        value("角色主键", role.getId());

        List<Long> three = pickPermissions(permissionService, "user:read", "user:add", "role:read");
        roleService.assignPermissionsToRole(role.getId(), three);
        check("分配后为 3 条", roleService.getRolePermissions(role.getId()).size() == 3);
        value("权限", codesOf(roleService.getRolePermissions(role.getId())));

        // 换成更少的一组，验证是替换而不是追加
        roleService.assignPermissionsToRole(role.getId(), pickPermissions(permissionService, "user:read"));
        check("重新分配是整体替换", roleService.getRolePermissions(role.getId()).size() == 1);

        roleService.assignPermissionsToRole(role.getId(), three);
        check("恢复为 3 条", roleService.getRolePermissions(role.getId()).size() == 3);
        return role;
    }

    /**
     * 用户与角色：分配、收回、再分配。
     *
     * 收回用的是传空列表，而不是另调一个清空方法。这是整体替换语义带来的好处：
     * “把这几个角色给他”和“一个都不给”是同一件事的两种参数，不需要两套接口。
     */
    private void assignRole(UserService userService, Role role) {
        System.out.println();
        System.out.println("  4. 用户-角色分配");
        User user = userService.login(NEW_USERNAME, RAW_PASSWORD);

        userService.assignRolesToUser(user.getId(), List.of(role.getId()));
        check("分配后有 1 个角色", userService.getUserRoles(user.getId()).size() == 1);
        value("角色", userService.getUserRoles(user.getId()).get(0).getRoleName());

        userService.assignRolesToUser(user.getId(), List.of());
        check("传空列表可收回全部角色", userService.getUserRoles(user.getId()).isEmpty());

        userService.assignRolesToUser(user.getId(), List.of(role.getId()));
        check("重新分配后又有了 1 个角色", userService.getUserRoles(user.getId()).size() == 1);
    }

    /** 权限计算：跨角色去重、父链继承、向下展开、覆盖剪枝、禁用角色不贡献权限。 */
    private void calculatePermissions(UserService userService, RoleService roleService,
                                      PermissionService permissionService) {
        System.out.println();
        System.out.println("  5. 权限计算（用户 → 角色 → 权限树）");
        User user = userService.login(NEW_USERNAME, RAW_PASSWORD);
        Set<String> codes = userService.getUserPermissionCodes(user.getId());
        value("权限码集合", codes);

        check("包含三条叶子权限", codes.containsAll(List.of("user:read", "user:add", "role:read")));
        check("沿父链继承出 user", codes.contains("user"));
        check("沿父链继承出 role", codes.contains("role"));
        check("沿父链一直补到根 system", codes.contains("system"));
        check("总数为 6（3 叶子 + 2 资源组 + 1 根）", codes.size() == 6);

        // 角色禁用之后，它贡献的权限应当全部消失
        Role role = roleService.findByRoleName(NEW_ROLE_NAME);
        roleService.disableRole(role.getId());
        check("角色禁用后不再贡献权限", userService.getUserPermissionCodes(user.getId()).isEmpty());
        roleService.enableRole(role.getId());
        check("角色启用后权限恢复", userService.getUserPermissionCodes(user.getId()).size() == 6);

        // 把角色的权限整体换成一个 system 组，验证向下继承：一行授予换回整棵子树
        Permission system = permissionService.findByPermCode("system");
        Permission deleteUser = permissionService.findByPermCode("user:delete");
        check("种子里有 system 与 user:delete", system != null && deleteUser != null);
        if (system == null || deleteUser == null) {
            return;
        }

        roleService.assignPermissionsToRole(role.getId(), List.of(system.getId()));
        Set<String> expanded = userService.getUserPermissionCodes(user.getId());
        value("授予 system 后展开", expanded);
        check("授予一个组换回 15 条", expanded.size() == 15);
        check("深层叶子被带出来", expanded.contains("user:add") && expanded.contains("perm:assign"));

        // 在授予组的同时明确拒绝一条，模拟界面上把某个子节点点掉
        roleService.assignPermissionsToRole(role.getId(), List.of(system.getId()),
                List.of(deleteUser.getId()));
        Set<String> denied = userService.getUserPermissionCodes(user.getId());
        value("拒绝 user:delete 后", denied);
        check("拒绝后剩 14 条", denied.size() == 14);
        check("被拒绝的那条不在集合里", !denied.contains("user:delete"));
        check("同分支其他权限不受影响", denied.contains("user:read") && denied.contains("user:update"));
    }

    /**
     * 权限树：构建与递归校验。
     *
     * 树是每次现建的，没有缓存。权限表只有九行，建一次的开销可以忽略，
     * 换来的是改了权限之后立刻生效，不会出现“界面已经改了但校验还是老结果”。
     */
    private void buildTree(PermissionService permissionService) {
        System.out.println();
        System.out.println("  6. 权限树构建与校验");
        PermissionComponent root = permissionService.buildPermissionTree();
        value("树结构", describeTree(root));
        check("节点数为 15（1 根 + 3 资源 + 11 权限）", root.collectCodes().size() == 15);
        check("能校验到叶子 user:add", permissionService.checkPermission("user:add", root));
        check("能校验到分组 user", permissionService.checkPermission("user", root));
        check("不存在的码返回 false", !permissionService.checkPermission("user:drop", root));
        check("null 码返回 false", !permissionService.checkPermission(null, root));
    }

    /**
     * 分页查询。
     *
     * 除了正常的翻页，还试了两个通配符。搜一个百分号如果返回了全部用户，
     * 说明 LIKE 的转义没做，这类问题在界面上看起来就像是“搜索框没起作用”。
     */
    private void paging(UserService userService) {
        System.out.println();
        System.out.println("  7. 按条件分页查询");
        List<User> first = userService.findUsersByCondition(null, 1, 2);
        List<User> second = userService.findUsersByCondition(null, 2, 2);
        check("第一页 2 条", first.size() == 2);
        check("第二页与第一页不重叠", second.stream().noneMatch(first::contains));
        check("总数为 4（种子 3 条 + 本次注册 1 条）", userService.countUsersByCondition(null) == 4);
        value("第一页", namesOf(first));
        value("第二页", namesOf(second));

        check("按用户名能查到", userService.findUsersByCondition(NEW_USERNAME, 1, 10).size() == 1);
        check("通配符被转义，% 不作为通配符", userService.findUsersByCondition("%", 1, 10).isEmpty());
        check("下划线被转义", userService.findUsersByCondition("_", 1, 10).isEmpty());
    }

    // ---------------------------------------------------------------- 失败路径

    /**
     * 失败路径：把各类拒绝集中触发一次。
     *
     * 分组顺序与四种异常对应：先是通用的参数校验失败，再是身份与状态，最后是角色与权限。
     * 每次都核对异常类型，避免“确实抛了但抛错了类型”这种情况被当成通过——
     * 类型错了说明校验落到了错误的层，上层据此给的提示也会是错的。
     */
    private void failurePath(UserService userService, RoleService roleService,
                             PermissionService permissionService) {
        title("二、失败路径");
        User user = userService.login(NEW_USERNAME, RAW_PASSWORD);
        long roleId = roleService.findByRoleName(NEW_ROLE_NAME).getId();

        System.out.println();
        System.out.println("  参数校验");
        rejected("用户名重复", BusinessException.class,
                () -> userService.register(User.forRegistration(NEW_USERNAME, RAW_PASSWORD, "dup@example.com")));
        rejected("用户名含空格", BusinessException.class,
                () -> userService.register(User.forRegistration("a b", RAW_PASSWORD, "x@example.com")));
        rejected("用户名过短", BusinessException.class,
                () -> userService.register(User.forRegistration("ab", RAW_PASSWORD, "x@example.com")));
        rejected("邮箱格式不对", BusinessException.class,
                () -> userService.register(User.forRegistration("ok_name", RAW_PASSWORD, "not-an-email")));
        rejected("口令少于 6 位", BusinessException.class,
                () -> userService.register(User.forRegistration("ok_name", "123", "x@example.com")));
        rejected("页码为 0", BusinessException.class,
                () -> userService.findUsersByCondition(null, 0, 10));
        rejected("每页超过 200 条", BusinessException.class,
                () -> userService.findUsersByCondition(null, 1, 201));

        System.out.println();
        System.out.println("  身份与状态");
        rejected("口令错误", BusinessException.class,
                () -> userService.login(NEW_USERNAME, "WrongPass1!"));
        rejected("用户不存在", UserNotFoundException.class,
                () -> userService.login("nobody", RAW_PASSWORD));
        rejected("按主键查不到用户", UserNotFoundException.class,
                () -> userService.findById(999999L));

        // 禁用之后登录应当被挡住，验证完再恢复，避免影响后面的步骤
        userService.disableUser(user.getId());
        rejected("禁用后登录", BusinessException.class,
                () -> userService.login(NEW_USERNAME, RAW_PASSWORD));
        userService.enableUser(user.getId());
        check("重新启用后恢复登录", userService.login(NEW_USERNAME, RAW_PASSWORD).isEnabled());

        System.out.println();
        System.out.println("  角色与权限");
        rejected("角色不存在", RoleNotFoundException.class, () -> roleService.findById(999999L));
        rejected("分配不存在的权限", PermissionDeniedException.class,
                () -> roleService.assignPermissionsToRole(roleId, List.of(999999L)));
        rejected("给不存在的角色分配权限", RoleNotFoundException.class,
                () -> roleService.assignPermissionsToRole(999999L, List.of(1L)));
        rejected("分配不存在的角色", RoleNotFoundException.class,
                () -> userService.assignRolesToUser(user.getId(), List.of(999999L)));
        rejected("给不存在的用户分配角色", UserNotFoundException.class,
                () -> userService.assignRolesToUser(999999L, List.of(roleId)));
        rejected("权限码与资源动作不一致", BusinessException.class,
                () -> permissionService.createPermission(
                        new Permission("report:write", "写报表", "report", "read")));
        rejected("权限码重复", BusinessException.class,
                () -> permissionService.createPermission(
                        new Permission("user:read", "重复的查看用户", "user", "read")));
    }

    // ---------------------------------------------------------------- 事务

    /**
     * 事务：让“先清空再写入”在中途失败，看原来的数据在不在。
     *
     * 这一段故意绕过业务层直接用 DAO 与事务模板。原因是业务层的参数校验发生在事务之前，
     * 想让“事务内第二步失败”发生，只能在模板里人为制造一个异常。
     */
    private void transactionPath(RoleService roleService) {
        title("三、事务边界");
        long roleId = roleService.findByRoleName(NEW_ROLE_NAME).getId();
        int before = roleService.getRolePermissions(roleId).size();
        value("事务前的权限条数", before);

        RoleDao roleDao = assembly.currentFactory().createRoleDao();
        PermissionDao permissionDao = assembly.currentFactory().createPermissionDao();
        long anyPermissionId = permissionDao.findAll().get(0).getId();
        TransactionTemplate template = new TransactionTemplate(assembly.manager().getDataSource());

        boolean thrown = false;
        try {
            template.run(() -> {
                roleDao.deletePermissionsByRoleId(roleId);
                roleDao.assignPermission(roleId, anyPermissionId);
                throw new IllegalStateException("演示用的人为失败");
            });
        } catch (IllegalStateException e) {
            thrown = true;
            value("事务内抛出的异常", e.getMessage());
        }
        check("异常被原样抛出", thrown);
        check("清空动作已回滚", roleService.getRolePermissions(roleId).size() == before);
        value("回滚后的权限条数", roleService.getRolePermissions(roleId).size());

        // 再确认一次正常提交的情形
        template.run(() -> {
            roleDao.deletePermissionsByRoleId(roleId);
            roleDao.assignPermission(roleId, anyPermissionId);
        });
        check("事务正常提交后只剩 1 条", roleService.getRolePermissions(roleId).size() == 1);
    }

    // ---------------------------------------------------------------- 辅助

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

    /** 拼权限码列表，按主键顺序。 */
    private static List<String> codesOf(List<Permission> permissions) {
        List<String> codes = new ArrayList<>();
        for (Permission permission : permissions) {
            codes.add(permission.getPermCode());
        }
        return codes;
    }

    /** 拼用户名列表。 */
    private static List<String> namesOf(List<User> users) {
        List<String> names = new ArrayList<>();
        for (User user : users) {
            names.add(user.getUsername());
        }
        return names;
    }

    /**
     * 把树画成一行，形如 root[user(4), role(3), perm(2)]。
     *
     * 这里一行类型判断都没有，靠的是组合模式的一致性：叶子的 getChildren 返回空列表，
     * 所以"有没有孩子"直接问就行，不需要先判断手里是叶子还是组。
     * 如果改成 instanceof，这段代码在叶子节点上就会多出一个永远走不到的分支。
     */
    private static String describeTree(PermissionComponent root) {
        StringBuilder text = new StringBuilder(root.getPermCode()).append('[');
        List<PermissionComponent> children = root.getChildren();
        for (int i = 0; i < children.size(); i++) {
            PermissionComponent child = children.get(i);
            if (i > 0) {
                text.append(", ");
            }
            text.append(child.getPermCode());
            int grandChildren = child.getChildren().size();
            if (grandChildren > 0) {
                text.append('(').append(grandChildren).append(')');
            }
        }
        return text.append(']').toString();
    }

    /** 打印分段标题。 */
    private static void title(String text) {
        System.out.println();
        System.out.println("--- " + text + " ---");
    }

    /** 打印观测值。 */
    private static void value(String label, Object value) {
        System.out.println("  " + label + "：" + value);
    }

    /** 打印一项检查结果，失败时计数。 */
    private void check(String name, boolean ok) {
        System.out.println((ok ? "  [通过] " : "  [失败] ") + name);
        if (!ok) {
            failures++;
        }
    }

    /** 断言某个操作被指定的业务异常拒绝，类型不符也记为失败。 */
    private void rejected(String label, Class<? extends BusinessException> expected, Action action) {
        try {
            action.run();
            check(label + "（实际未抛出异常）", false);
        } catch (BusinessException e) {
            boolean matched = expected.isInstance(e);
            String detail = e.getClass().getSimpleName() + "：" + e.getMessage();
            if (matched) {
                check(label + " → " + detail, true);
            } else {
                check(label + " → " + detail + "（期望 " + expected.getSimpleName() + "）", false);
            }
        }
    }

    /** 允许把有返回值的方法调用当成语句传入，省去每处写 return null。 */
    @FunctionalInterface
    private interface Action {
        void run();
    }
}
