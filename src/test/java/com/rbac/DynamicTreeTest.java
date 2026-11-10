package com.rbac;

import com.rbac.demo.Assembly;
import com.rbac.model.Permission;
import com.rbac.model.Role;
import com.rbac.model.User;
import com.rbac.model.UserStatus;
import com.rbac.pattern.composite.PermissionComponent;
import com.rbac.service.PermissionService;
import com.rbac.service.RoleService;
import com.rbac.service.UserService;
import com.rbac.service.exception.BusinessException;

import java.util.List;
import java.util.Set;

/**
 * 动态权限管理与用户维度权限验证的验证程序。
 *
 * 覆盖三块：节点的添加、删除、移动（含环检测），以及"某个用户有没有某条权限路径"。
 * 这几件事的共同点是都会改动数据，所以每一段结束都把状态复原，避免后面的断言被前面的操作影响。
 *
 * 用法：DynamicTreeTest [sqlite|mysql]，不传参默认 sqlite。开始前会重建表结构与种子数据。
 */
public final class DynamicTreeTest {

    /** 演示用的临时账号与角色，种子里没有，避免撞名。 */
    private static final String USERNAME = "kate";
    private static final String PASSWORD = "Passw0rd!";

    /** 新建权限用的资源名，种子数据里是 user / role / perm 三个，这里用 report 避开。 */
    private static final String RESOURCE = "report";

    private static int passed;
    private static int failed;

    private DynamicTreeTest() {
    }

    /** 入口：装配、重建库，依次验证动态管理与用户维度校验。 */
    public static void main(String[] args) {
        String family = args.length > 0 && args[0] != null && !args[0].trim().isEmpty()
                ? args[0].trim()
                : "sqlite";
        System.setProperty("db.current", family);

        System.out.println("=== 动态权限管理与权限验证 ===");
        Assembly assembly = Assembly.bootstrap();
        try {
            assembly.resetSchema();
            createNodes(assembly);
            moveNodes(assembly);
            deleteNodes(assembly);
            userPermission(assembly);
        } finally {
            assembly.close();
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
     * 添加节点：先建组，再往组里挂叶子。
     *
     * 这一段顺带修掉了一个以前没暴露的问题——早期的权限码校验假设"码一定是 resource:action"，
     * 组节点（码等于资源名、动作是 *）根本创建不出来，动态管理的第一种操作就走不通。
     */
    private static void createNodes(Assembly assembly) {
        section("添加节点");

        PermissionService service = assembly.permissionService();
        Permission system = service.findByPermCode("system");
        check("种子里有 system 根节点", system != null);
        if (system == null) {
            return;
        }

        // 挂到 system 下面而不是作为第二个根：多根时建树器会造一个虚拟根，
        // 路径前缀就变成 root，后面所有断言都要跟着改，没必要。
        Permission group = new Permission();
        group.setPermCode(RESOURCE);
        group.setPermName("报表管理");
        group.setResource(RESOURCE);
        group.setAction("*");
        group.setParentId(system.getId());
        Permission saved = service.createPermission(group);
        check("能创建组节点", saved.getId() != null && "report".equals(saved.getPermCode()));
        check("组节点不是叶子", !saved.isLeaf() && saved.getParentId().equals(system.getId()));

        Permission leaf = new Permission();
        leaf.setPermCode(RESOURCE + ":read");
        leaf.setPermName("查看报表");
        leaf.setResource(RESOURCE);
        leaf.setAction("read");
        leaf.setParentId(saved.getId());
        Permission savedLeaf = service.createPermission(leaf);
        check("能把叶子挂到组下", savedLeaf.getId() != null && savedLeaf.getParentId().equals(saved.getId()));

        Permission badCode = new Permission();
        badCode.setPermCode("wrong:code");
        badCode.setPermName("错误的码");
        badCode.setResource(RESOURCE);
        badCode.setAction("write");
        check("组节点的码必须等于资源名", expectMessage(() -> service.createPermission(badCode)));

        Permission orphan = new Permission();
        orphan.setPermCode("nobody:read");
        orphan.setPermName("孤儿");
        orphan.setResource("nobody");
        orphan.setAction("read");
        orphan.setParentId(999999L);
        check("父节点不存在时拒绝创建", expectMessage(() -> service.createPermission(orphan)));

        Permission underLeaf = new Permission();
        underLeaf.setPermCode("under:leaf");
        underLeaf.setPermName("叶子下面");
        underLeaf.setResource("under");
        underLeaf.setAction("leaf");
        underLeaf.setParentId(savedLeaf.getId());
        check("不能把节点挂到叶子下面", expectMessage(() -> service.createPermission(underLeaf)));

        // 建完看一眼树，确认新分支进了结构
        PermissionComponent root = service.buildPermissionTree();
        check("新分支出现在树里", service.findByPath("system:report:read", root) != null);
    }

    /**
     * 移动节点：改父节点，权限码不变。
     *
     * 重点是环检测。父子关系一旦成环，getPermissionPath 那个往上走的循环永远到不了头，
     * 表现不是报错而是接口卡死，所以必须在写库之前拦住。
     */
    private static void moveNodes(Assembly assembly) {
        section("移动节点与环检测");

        PermissionService service = assembly.permissionService();
        Permission report = service.findByPermCode(RESOURCE);
        Permission read = service.findByPermCode(RESOURCE + ":read");
        Permission roleGroup = service.findByPermCode("role");
        Permission roleRead = service.findByPermCode("role:read");
        check("前置数据齐备", report != null && read != null && roleGroup != null && roleRead != null);
        if (report == null || read == null || roleGroup == null || roleRead == null) {
            return;
        }

        // 把 report 分支挪到 role 下面，路径应该从 system:report:read 变成 system:role:report:read
        PermissionComponent before = service.buildPermissionTree();
        check("移动前路径是 system:report:read", service.checkPath("system:report:read", before));

        service.movePermission(report.getId(), roleGroup.getId());
        PermissionComponent after = service.buildPermissionTree();
        check("移动后路径变成 system:role:report:read",
                service.checkPath("system:role:report:read", after));
        check("移动后旧路径不再成立", !service.checkPath("system:report:read", after));
        check("权限码本身不变（仍是 report:read）",
                (RESOURCE + ":read").equals(service.findByPermCode(RESOURCE + ":read").getPermCode()));

        // 真正的环：把 system 移到 user 下面，user 是 system 的子节点且本身是组，
        // 会先通过"目标是组"这一关，才轮到环检测拦住它
        Permission system = service.findByPermCode("system");
        Permission userGroup = service.findByPermCode("user");
        check("前置数据齐备（system 与 user 都是组）",
                system != null && userGroup != null && !system.isLeaf() && !userGroup.isLeaf());
        if (system != null && userGroup != null) {
            check("不能移动到自己的子树下",
                    expectMessage(() -> service.movePermission(system.getId(), userGroup.getId())));
        }
        check("不能移动到叶子下面",
                expectMessage(() -> service.movePermission(report.getId(), roleRead.getId())));
        check("不能移动到自己身上",
                expectMessage(() -> service.movePermission(report.getId(), report.getId())));

        // 移回原位，后面的断言依赖种子结构
        service.movePermission(report.getId(), system.getId());
        PermissionComponent restored = service.buildPermissionTree();
        check("移回 system 之后路径恢复", service.checkPath("system:report:read", restored));
    }

    /** 删除节点：有子节点时拦住，先删子再删组。 */
    private static void deleteNodes(Assembly assembly) {
        section("删除节点");

        PermissionService service = assembly.permissionService();
        Permission report = service.findByPermCode(RESOURCE);
        Permission read = service.findByPermCode(RESOURCE + ":read");
        check("前置数据齐备", report != null && read != null);
        if (report == null || read == null) {
            return;
        }

        check("有子节点的组不能直接删", expectMessage(() -> service.deletePermission(report.getId())));
        check("子节点还在", service.findByPermCode(RESOURCE + ":read") != null);

        service.deletePermission(read.getId());
        check("先删子节点成功", service.findByPermCode(RESOURCE + ":read") == null);

        service.deletePermission(report.getId());
        check("子节点清空后能删组", service.findByPermCode(RESOURCE) == null);
        check("删除后树里也查不到",
                service.findByPath("system:report", service.buildPermissionTree()) == null);
    }

    /**
     * 用户维度的路径校验。
     *
     * 与 checkPath 的区别是它认人：同一个路径对不同用户可能给出不同答案，
     * 答案取决于这个用户的角色授了什么、又被拒绝过什么。
     */
    private static void userPermission(Assembly assembly) {
        section("用户维度的权限验证");

        UserService userService = assembly.userService();
        RoleService roleService = assembly.roleService();
        PermissionService permissionService = assembly.permissionService();

        User user = new User();
        user.setUsername(USERNAME);
        user.setPlainPassword(PASSWORD);
        user.setEmail(USERNAME + "@example.com");
        user.setStatus(UserStatus.ENABLED);
        User saved = userService.register(user);

        Role role = roleService.createRole(new Role("KATE_ROLE", "验证权限路径用"));
        userService.assignRolesToUser(saved.getId(), List.of(role.getId()));

        Permission system = permissionService.findByPermCode("system");
        Permission deleteUser = permissionService.findByPermCode("user:delete");
        check("前置数据齐备", system != null && deleteUser != null);
        if (system == null || deleteUser == null) {
            return;
        }

        // 授 system，靠继承拿到整棵树
        roleService.assignPermissionsToRole(role.getId(), List.of(system.getId()));
        check("路径存在且用户有权限 → true", userService.hasPermission(saved.getId(), "system:user:add"));
        check("深层路径同样成立", userService.hasPermission(saved.getId(), "system:perm:assign"));
        check("组那一层也算有权限", userService.hasPermission(saved.getId(), "system:role"));

        // 拒绝一条，这个用户的答案就该变
        roleService.assignPermissionsToRole(role.getId(), List.of(system.getId()),
                List.of(deleteUser.getId()));
        check("被拒绝后该路径为 false", !userService.hasPermission(saved.getId(), "system:user:delete"));
        check("同分支其他路径不受影响", userService.hasPermission(saved.getId(), "system:user:add"));

        // 路径本身不成立时，跟用户有没有权限无关
        check("不存在的路径为 false", !userService.hasPermission(saved.getId(), "system:user:drop"));
        check("不从根开始的路径为 false", !userService.hasPermission(saved.getId(), "user:add"));

        // 没有这个权限的用户，同一条路径答案不同
        User alice = assembly.currentFactory().createUserDao().findByUsername("alice");
        check("另一个用户对同一条路径的答案可以不同",
                alice != null && userService.hasPermission(alice.getId(), "system:user:read")
                        && !userService.hasPermission(alice.getId(), "system:user:add"));

        check("用户不存在时抛业务异常", expectMessage(() -> userService.hasPermission(999999L, "system")));
    }

    /** 捕获业务异常并返回消息，没有抛异常时返回 null。用来确认某次调用确实被拒绝了。 */
    private static String expectMessage(Runnable action) {
        try {
            action.run();
            return null;
        } catch (BusinessException e) {
            return e.getMessage();
        }
    }

    /** 分组标题。 */
    private static void section(String name) {
        System.out.println();
        System.out.println("--- " + name + " ---");
    }

    /** 单条断言，expectMessage 返回非 null 表示确实抛了业务异常。 */
    private static void check(String name, boolean ok) {
        System.out.println((ok ? "  [通过] " : "  [失败] ") + name);
        if (ok) {
            passed++;
        } else {
            failed++;
        }
    }

    /** 断言某次调用抛出了业务异常，并打印它的消息。 */
    private static void check(String name, String message) {
        boolean ok = message != null;
        System.out.println((ok ? "  [通过] " : "  [失败] ") + name
                + (ok ? "：" + message : "（没有抛出业务异常）"));
        if (ok) {
            passed++;
        } else {
            failed++;
        }
    }
}
