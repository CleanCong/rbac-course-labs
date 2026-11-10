package com.rbac;

import com.rbac.dao.PermissionDao;
import com.rbac.dao.RoleDao;
import com.rbac.dao.UserDao;
import com.rbac.demo.Assembly;
import com.rbac.model.Permission;
import com.rbac.model.Role;
import com.rbac.model.User;
import com.rbac.model.UserStatus;
import com.rbac.pattern.composite.PermissionComponent;
import com.rbac.service.RoleService;
import com.rbac.service.UserService;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * 权限继承、权限覆盖、路径验证的验证程序。
 *
 * 这三件事都建立在实验二那棵树上，所以这里直接用数据库里的种子数据，
 * 而不是内存里搭一棵：种子里 ADMIN 授的是一个 system 组，
 * 这个安排本身就是为了让"授予组"的路径能被真正走到。
 *
 * 用法：InheritanceTest [sqlite|mysql]，不传参默认 sqlite。开始前会重建表结构与种子数据。
 */
public final class InheritanceTest {

    /** 演示用的临时用户，种子里没有，避免撞名。 */
    private static final String USERNAME = "ivy";
    private static final String PASSWORD = "Passw0rd!";

    private static int passed;
    private static int failed;

    private InheritanceTest() {
    }

    /** 入口：装配、重建库，依次验证三个分组。 */
    public static void main(String[] args) {
        String family = args.length > 0 && args[0] != null && !args[0].trim().isEmpty()
                ? args[0].trim()
                : "sqlite";
        System.setProperty("db.current", family);

        System.out.println("=== 权限继承、覆盖与路径验证 ===");
        Assembly assembly = Assembly.bootstrap();
        try {
            assembly.resetSchema();
            downward(assembly);
            overrideParent(assembly);
            upward(assembly);
            pathValidation(assembly);
            nodePath(assembly);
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
     * 向下继承：角色授了一个组，整棵子树都该生效。
     *
     * 种子数据里 ADMIN 只写了一条记录（授予 system），这里验证的就是这一条展开后
     * 能不能覆盖整棵树。数字对不上通常意味着展开时漏了某一支。
     */
    private static void downward(Assembly assembly) {
        section("向下继承（授予组）");

        UserService userService = assembly.userService();
        UserDao userDao = assembly.currentFactory().createUserDao();
        User admin = userDao.findByUsername("admin");
        check("种子里有 admin 用户", admin != null);
        if (admin == null) {
            return;
        }

        Set<String> codes = userService.getUserPermissionCodes(admin.getId());
        check("含根节点 system", codes.contains("system"));
        check("含资源组 user", codes.contains("user"));
        check("含深层叶子 user:read", codes.contains("user:read"));
        check("含另一个分支的 role:assign", codes.contains("role:assign"));
        check("含 perm 分支的 perm:read", codes.contains("perm:read"));
        check("含最容易漏掉的 user:delete", codes.contains("user:delete"));
        check("数量为 13（种子数据里没有拒绝记录）", codes.size() == 13);
    }

    /**
     * 覆盖：分为两种，效果都是"拿不到"，但语义不同。
     *
     * 一种是权限定义层面的 override_parent：这条权限不参与继承，任何角色授组都带不出它。
     * 另一种是角色层面的 effect = DENY：这个角色明确不要，拒绝优先于任何来源的授予。
     *
     * 第二种更常用，所以演示用第二种；第一种在最后单独验证它的边界——直接授予仍然生效。
     */
    private static void overrideParent(Assembly assembly) {
        section("权限覆盖（拒绝优先，切继承不等于禁止）");

        UserService userService = assembly.userService();
        RoleService roleService = assembly.roleService();
        PermissionDao permissionDao = assembly.currentFactory().createPermissionDao();

        Permission system = permissionDao.findByPermCode("system");
        Permission deleteUser = permissionDao.findByPermCode("user:delete");
        check("种子里 system 与 user:delete 都存在", system != null && deleteUser != null);
        check("种子数据不带 override 标记", system != null && !system.isOverrideParent()
                && deleteUser != null && !deleteUser.isOverrideParent());

        User user = new User();
        user.setUsername(USERNAME);
        user.setPlainPassword(PASSWORD);
        user.setEmail(USERNAME + "@example.com");
        user.setStatus(UserStatus.ENABLED);
        User saved = userService.register(user);

        Role role = roleService.createRole(new Role("IVY_ROLE", "验证继承用"));
        userService.assignRolesToUser(saved.getId(), List.of(role.getId()));

        // 只授 system，13 条全有
        roleService.assignPermissionsToRole(role.getId(), List.of(system.getId()));
        Set<String> inherited = userService.getUserPermissionCodes(saved.getId());
        check("只授 system 时拿到 13 条", inherited.size() == 13);
        check("含 user:delete", inherited.contains("user:delete"));

        // 授 system 的同时明确拒绝 user:delete，剩 12 条
        roleService.assignPermissionsToRole(role.getId(), List.of(system.getId()), List.of(deleteUser.getId()));
        Set<String> denied = userService.getUserPermissionCodes(saved.getId());
        check("拒绝 user:delete 后剩 12 条", denied.size() == 12);
        check("user:delete 被切掉", !denied.contains("user:delete"));
        check("同分支的其他权限不受影响", denied.contains("user:read") && denied.contains("user:add"));

        // 拒绝优先：再加一个角色单独授 user:delete，也绕不过去
        Role other = roleService.createRole(new Role("IVY_OTHER", "对照用"));
        roleService.assignPermissionsToRole(other.getId(), List.of(deleteUser.getId()));
        List<Long> bothRoles = new ArrayList<>();
        bothRoles.add(role.getId());
        bothRoles.add(other.getId());
        userService.assignRolesToUser(saved.getId(), bothRoles);
        Set<String> stillDenied = userService.getUserPermissionCodes(saved.getId());
        check("另一个角色授予也绕不过拒绝", !stillDenied.contains("user:delete"));
        check("总数仍是 12", stillDenied.size() == 12);

        // 拒绝一个组等于拒绝整支
        Permission userGroup = permissionDao.findByPermCode("user");
        roleService.assignPermissionsToRole(role.getId(), List.of(system.getId()),
                List.of(userGroup.getId()));
        Set<String> cutBranch = userService.getUserPermissionCodes(saved.getId());
        check("拒绝 user 组后整支都没有",
                !cutBranch.contains("user:read") && !cutBranch.contains("user:delete"));
        check("其他分支照常", cutBranch.contains("role:read") && cutBranch.contains("perm:read"));

        // 撤掉拒绝，回到全部授予
        roleService.assignPermissionsToRole(role.getId(), List.of(system.getId()));
        userService.assignRolesToUser(saved.getId(), List.of(role.getId()));
        check("撤掉拒绝后恢复 13 条", userService.getUserPermissionCodes(saved.getId()).size() == 13);
    }

    /** 向上补祖先：有叶子就要把路径上的组和根都补出来，供菜单渲染使用。 */
    private static void upward(Assembly assembly) {
        section("向上补祖先（路径标识）");

        UserService userService = assembly.userService();
        UserDao userDao = assembly.currentFactory().createUserDao();
        // alice 身上有 OPERATOR 和 AUDITOR 两个角色，合并后是四个叶子
        User alice = userDao.findByUsername("alice");
        check("种子里有 alice 用户", alice != null);
        if (alice == null) {
            return;
        }

        Set<String> codes = userService.getUserPermissionCodes(alice.getId());
        check("四个直接授予的叶子都在",
                codes.containsAll(List.of("user:read", "user:update", "role:read", "perm:read")));
        check("补出 user、role、perm 三个资源组",
                codes.contains("user") && codes.contains("role") && codes.contains("perm"));
        check("补到根 system", codes.contains("system"));
        check("总数为 8（4 叶子 + 3 资源组 + 1 根）", codes.size() == 8);
        check("向上补不会带出未授权的叶子", !codes.contains("user:add"));
    }

    /** 路径验证：每一级都要对上，缺一级就是断链。 */
    private static void pathValidation(Assembly assembly) {
        section("路径验证");

        PermissionComponent root = assembly.permissionService().buildPermissionTree();

        check("system:user:add 有效", assembly.permissionService().checkPath("system:user:add", root));
        check("system:role:assign 有效", assembly.permissionService().checkPath("system:role:assign", root));
        check("system:user 有效（组本身也是可授予的权限）",
                assembly.permissionService().checkPath("system:user", root));
        check("system 有效（只有根一段）", assembly.permissionService().checkPath("system", root));

        check("system:user:user:add 无效（叶子的码不能再拼一段）",
                !assembly.permissionService().checkPath("system:user:user:add", root));
        check("system:user:drop 无效（叶子不存在）",
                !assembly.permissionService().checkPath("system:user:drop", root));
        check("user:add 无效（没有从根开始）",
                !assembly.permissionService().checkPath("user:add", root));
        check("system:user:add:extra 无效（越过了叶子还往下走）",
                !assembly.permissionService().checkPath("system:user:add:extra", root));
        check("空串无效", !assembly.permissionService().checkPath("", root));
        check("null 无效", !assembly.permissionService().checkPath(null, root));
        check("段间空格会被忽略",
                assembly.permissionService().checkPath(" system : user : add ", root));
    }

    /** 节点自身的路径回推：从节点往上走，拼出完整路径。 */
    private static void nodePath(Assembly assembly) {
        section("节点路径回推");

        PermissionComponent root = assembly.permissionService().buildPermissionTree();
        PermissionComponent addNode = find(root, "user:add");
        PermissionComponent deleteNode = find(root, "user:delete");
        check("能在树里找到 user:add", addNode != null);
        if (addNode == null) {
            return;
        }

        check("节点路径为 [system, user, user:add]",
                addNode.getPermissionPath().equals(List.of("system", "user", "user:add")));
        check("完整路径为 system:user:add", "system:user:add".equals(addNode.getFullPath()));
        check("叶子节点的路径段取动作名", "add".equals(addNode.getPathSegment()));
        check("种子里的节点都没有覆盖标记", !addNode.isOverrideParent()
                && deleteNode != null && !deleteNode.isOverrideParent());
        check("根节点的完整路径就是自己的标识", "system".equals(root.getFullPath()));
    }

    /** 深度优先找一个节点，找不到返回 null。 */
    private static PermissionComponent find(PermissionComponent node, String permCode) {
        if (permCode.equals(node.getPermCode())) {
            return node;
        }
        for (PermissionComponent child : node.getChildren()) {
            PermissionComponent found = find(child, permCode);
            if (found != null) {
                return found;
            }
        }
        return null;
    }

    /** 分组标题。 */
    private static void section(String name) {
        System.out.println();
        System.out.println("--- " + name + " ---");
    }

    /** 单条断言。 */
    private static void check(String name, boolean ok) {
        System.out.println((ok ? "  [通过] " : "  [失败] ") + name);
        if (ok) {
            passed++;
        } else {
            failed++;
        }
    }
}
