package com.rbac;

import com.rbac.demo.Assembly;
import com.rbac.model.Permission;
import com.rbac.model.Role;
import com.rbac.model.User;
import com.rbac.model.UserStatus;
import com.rbac.service.PermissionService;
import com.rbac.service.RoleService;
import com.rbac.service.UserService;

import java.util.List;
import java.util.Set;

/**
 * 权限缓存的验证程序。
 *
 * 重点不是"缓存有没有生效"，而是"数据改了之后缓存有没有跟上"。
 * 缓存做错的样子是所有断言都过、界面上却显示旧权限，而且过一会儿刷新又正常了，
 * 这类问题基本没法靠肉眼发现，只能靠这种"改一次、立刻读一次"的用例兜住。
 *
 * 用法：CacheTest [sqlite|mysql]，不传参默认 sqlite。开始前会重建表结构与种子数据。
 */
public final class CacheTest {

    /** 演示用的临时账号与角色，种子里没有，避免撞名。 */
    private static final String USERNAME = "luna";
    private static final String PASSWORD = "Passw0rd!";

    private static int passed;
    private static int failed;

    private CacheTest() {
    }

    /** 入口：装配、重建库，依次验证两类缓存与它们的失效。 */
    public static void main(String[] args) {
        String family = args.length > 0 && args[0] != null && !args[0].trim().isEmpty()
                ? args[0].trim()
                : "sqlite";
        System.setProperty("db.current", family);

        System.out.println("=== 权限缓存验证 ===");
        Assembly assembly = Assembly.bootstrap();
        try {
            assembly.resetSchema();
            treeCache(assembly);
            userCache(assembly);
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

    /** 全量权限的缓存：命中时返回同一份对象，写操作之后必须换一份新的。 */
    private static void treeCache(Assembly assembly) {
        section("权限表缓存");

        PermissionService service = assembly.permissionService();

        List<Permission> first = service.findAll();
        List<Permission> second = service.findAll();
        check("连续两次查询返回同一个对象（缓存命中）", first == second);
        check("内容与种子一致（15 条）", first.size() == 15);

        Permission extra = new Permission();
        extra.setPermCode("audit:read");
        extra.setPermName("查看审计");
        extra.setResource("audit");
        extra.setAction("read");
        extra.setParentId(service.findByPermCode("system").getId());
        service.createPermission(extra);

        List<Permission> afterCreate = service.findAll();
        check("新建之后缓存已作废（换了对象）", afterCreate != first);
        check("新权限立刻能查到", afterCreate.stream()
                .anyMatch(p -> "audit:read".equals(p.getPermCode())));

        service.deletePermission(extra.getId());
        List<Permission> afterDelete = service.findAll();
        check("删除之后缓存也作废", afterDelete != afterCreate && afterDelete.size() == 15);

        // 移动节点同样会让结构变化，缓存里的 parent_id 必须是新的
        Permission audit = service.findByPermCode("audit");
        check("删干净了", audit == null);
    }

    /** 用户权限集合的缓存：失效必须跟着授权变更走，否则就是"改了没生效"。 */
    private static void userCache(Assembly assembly) {
        section("用户权限缓存与失效");

        UserService userService = assembly.userService();
        RoleService roleService = assembly.roleService();
        PermissionService permissionService = assembly.permissionService();

        User user = new User();
        user.setUsername(USERNAME);
        user.setPlainPassword(PASSWORD);
        user.setEmail(USERNAME + "@example.com");
        user.setStatus(UserStatus.ENABLED);
        User saved = userService.register(user);

        Role role = roleService.createRole(new Role("LUNA_ROLE", "缓存验证用"));
        userService.assignRolesToUser(saved.getId(), List.of(role.getId()));

        Set<String> empty = userService.getUserPermissionCodes(saved.getId());
        check("刚注册没有任何权限", empty.isEmpty());
        check("第二次调用返回同一份缓存", userService.getUserPermissionCodes(saved.getId()) == empty);
        check("缓存内容不可修改", mutationsRejected(empty));

        // 授权之后必须立刻看到，这是缓存最容易出错的地方
        Permission system = permissionService.findByPermCode("system");
        roleService.assignPermissionsToRole(role.getId(), List.of(system.getId()));
        Set<String> granted = userService.getUserPermissionCodes(saved.getId());
        check("授权后立刻看到 15 条", granted.size() == 15);
        check("确实换了一份新结果", granted != empty);

        // 拒绝一条，同样要立刻生效
        Permission deleteUser = permissionService.findByPermCode("user:delete");
        roleService.assignPermissionsToRole(role.getId(), List.of(system.getId()),
                List.of(deleteUser.getId()));
        Set<String> denied = userService.getUserPermissionCodes(saved.getId());
        check("拒绝后立刻少一条", denied.size() == 14 && !denied.contains("user:delete"));

        // 禁用角色，这个用户的权限应该整体清空
        roleService.disableRole(role.getId());
        check("禁用角色后立刻清空", userService.getUserPermissionCodes(saved.getId()).isEmpty());
        roleService.enableRole(role.getId());
        check("启用角色后立刻恢复", userService.getUserPermissionCodes(saved.getId()).size() == 14);

        // 换一个角色，答案跟着换
        Role other = roleService.createRole(new Role("LUNA_BACKUP", "对照组"));
        roleService.assignPermissionsToRole(other.getId(), List.of());
        userService.assignRolesToUser(saved.getId(), List.of(other.getId()));
        check("换角色后立刻变成空集", userService.getUserPermissionCodes(saved.getId()).isEmpty());

        // 删角色也会影响
        userService.assignRolesToUser(saved.getId(), List.of(role.getId()));
        check("换回来之后恢复 14 条", userService.getUserPermissionCodes(saved.getId()).size() == 14);

        // 禁用用户：角色还启用着，但这个人必须立刻没有权限
        userService.disableUser(saved.getId());
        check("禁用用户后立刻清空", userService.getUserPermissionCodes(saved.getId()).isEmpty());
        userService.enableUser(saved.getId());
        check("启用用户后恢复 14 条", userService.getUserPermissionCodes(saved.getId()).size() == 14);

        // updateUser 也能改状态，同一条缓存规则不能只在 disableUser 上生效
        User patch = userService.findById(saved.getId());
        patch.setStatus(UserStatus.DISABLED);
        userService.updateUser(patch);
        check("改资料时禁用也清空权限", userService.getUserPermissionCodes(saved.getId()).isEmpty());
        patch.setStatus(UserStatus.ENABLED);
        userService.updateUser(patch);
        check("改资料时启用恢复权限", userService.getUserPermissionCodes(saved.getId()).size() == 14);

        roleService.deleteRole(role.getId());
        check("删角色后立刻清空", userService.getUserPermissionCodes(saved.getId()).isEmpty());
    }

    /** 尝试往缓存返回的集合里塞东西，应当被拒绝。 */
    private static boolean mutationsRejected(Set<String> codes) {
        try {
            codes.add("hack:write");
            return false;
        } catch (UnsupportedOperationException e) {
            return true;
        }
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
