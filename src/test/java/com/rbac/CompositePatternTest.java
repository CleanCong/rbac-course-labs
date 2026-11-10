package com.rbac;

import com.rbac.pattern.composite.PermissionComponent;
import com.rbac.pattern.composite.PermissionComponentSafe;
import com.rbac.pattern.composite.PermissionGroup;
import com.rbac.pattern.composite.PermissionGroupSafe;
import com.rbac.pattern.composite.SinglePermission;
import com.rbac.pattern.composite.SinglePermissionSafe;

import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.List;

/**
 * 组合模式本身的验证，不连数据库。
 *
 * 数据模型那部分由 DaoIntegrationTest 和 ServiceIntegrationTest 覆盖，
 * 这里只关心模式本身：透明式和安全式各自能不能正确递归、路径对不对、
 * 叶子节点误用会不会报错、两套的校验结果是否一致。
 *
 * 树是手工搭的，和数据库里那棵同构：
 *
 * <pre>
 *   system
 *   ├── user
 *   │   ├── user:add
 *   │   └── user:read
 *   └── role
 *       └── role:assign
 * </pre>
 */
public final class CompositePatternTest {

    private static int passed;
    private static int failed;

    private CompositePatternTest() {
    }

    /** 入口：依次跑透明式、安全式、两者的对比。 */
    public static void main(String[] args) {
        System.out.println("=== 组合模式验证 ===");
        transparent();
        safe();
        compareInterfaces();
        System.out.println();
        System.out.println(failed == 0
                ? "全部通过：" + passed + " 项"
                : "通过 " + passed + " 项，失败 " + failed + " 项");
        if (failed > 0) {
            System.exit(1);
        }
    }

    /** 透明式：客户端拿到接口就能用，不需要知道节点是组还是叶子。 */
    private static void transparent() {
        section("透明式");

        PermissionGroup system = new PermissionGroup("system", "系统管理");
        PermissionGroup user = new PermissionGroup("user", "用户管理");
        SinglePermission add = new SinglePermission("user:add", "新增用户");
        SinglePermission read = new SinglePermission("user:read", "查看用户");
        PermissionGroup role = new PermissionGroup("role", "角色管理");
        SinglePermission assign = new SinglePermission("role:assign", "分配角色");

        user.add(add);
        user.add(read);
        role.add(assign);
        system.add(user);
        system.add(role);

        check("能递归校验到深层叶子 user:add", system.checkPermission("user:add"));
        check("能校验到中间组 user", system.checkPermission("user"));
        check("能校验到根 system", system.checkPermission("system"));
        check("不存在的码返回 false", !system.checkPermission("user:delete"));
        check("null 返回 false", !system.checkPermission(null));
        check("节点总数为 6", system.collectCodes().size() == 6);

        check("叶子节点的路径是 [system, user, user:add]",
                add.getPermissionPath().equals(List.of("system", "user", "user:add")));
        check("中间组的路径是 [system, user]",
                user.getPermissionPath().equals(List.of("system", "user")));
        check("根节点的路径只有自己", system.getPermissionPath().equals(List.of("system")));

        // 透明式的代价：接口上有 add，叶子做不到，只能抛异常
        boolean addRejected = false;
        try {
            add.add(new SinglePermission("x", "x"));
        } catch (UnsupportedOperationException e) {
            addRejected = true;
        }
        check("叶子调用 add 抛 UnsupportedOperationException", addRejected);

        boolean removeRejected = false;
        try {
            add.remove(read);
        } catch (UnsupportedOperationException e) {
            removeRejected = true;
        }
        check("叶子调用 remove 抛 UnsupportedOperationException", removeRejected);

        check("叶子 getChildren 返回空列表", add.getChildren().isEmpty());

        // 摘掉一个子节点之后，树和路径都要跟着变
        user.remove(add);
        check("移除后校验不到 user:add", !system.checkPermission("user:add"));
        check("移除后节点数变成 5", system.collectCodes().size() == 5);
        check("被摘下的节点不再有父节点，路径只剩自己",
                add.getPermissionPath().equals(List.of("user:add")));

        // 再挂回去，验证 add 是幂等的
        user.add(add);
        user.add(add);
        check("重复挂载同一个节点不会出现两份", system.collectCodes().size() == 6);

        // 覆盖标记是节点自身的属性，建树时要能带上来。
        // 这里只在内存里验证标记本身，真正的剪枝发生在业务层的权限计算里。
        check("默认不带覆盖标记", !system.isOverrideParent() && !add.isOverrideParent());
        PermissionGroup markedGroup = new PermissionGroup("audit", "审计", true);
        SinglePermission markedLeaf = new SinglePermission("audit:read", "查看审计", true);
        check("组节点可以带覆盖标记", markedGroup.isOverrideParent());
        check("叶子节点也可以带覆盖标记", markedLeaf.isOverrideParent());
        check("覆盖标记不影响校验与路径",
                markedLeaf.checkPermission("audit:read")
                        && markedLeaf.getPermissionPath().equals(List.of("audit:read")));
    }

    /** 安全式：接口上没有 add/remove，客户端要加节点必须先转型。 */
    private static void safe() {
        section("安全式");

        PermissionGroupSafe system = new PermissionGroupSafe("system", "系统管理");
        PermissionGroupSafe user = new PermissionGroupSafe("user", "用户管理");
        SinglePermissionSafe add = new SinglePermissionSafe("user:add", "新增用户");
        SinglePermissionSafe read = new SinglePermissionSafe("user:read", "查看用户");

        // 这两行是安全式的日常写法：手里类型明确是组，可以直接 add
        user.add(add);
        user.add(read);
        system.add(user);

        check("能递归校验到深层叶子 user:add", system.checkPermission("user:add"));
        check("能校验到中间组 user", system.checkPermission("user"));
        check("不存在的码返回 false", !system.checkPermission("role:assign"));
        check("节点总数为 4（system、user、user:add、user:read）", system.collectCodes().size() == 4);
        check("叶子路径是 [system, user, user:add]",
                add.getPermissionPath().equals(List.of("system", "user", "user:add")));
        check("叶子 getChildren 返回空列表", add.getChildren().isEmpty());

        // 遍历时拿到的是接口类型，想加节点必须转型，这是安全式的代价
        PermissionComponentSafe asInterface = user;
        boolean castRequired = asInterface instanceof PermissionGroupSafe;
        check("遍历结果需要转型才能加子节点", castRequired);
        ((PermissionGroupSafe) asInterface).add(new SinglePermissionSafe("user:delete", "删除用户"));
        check("转型后加节点生效", system.checkPermission("user:delete"));

        user.remove(add);
        check("移除后校验不到 user:add", !system.checkPermission("user:add"));
    }

    /** 用反射确认两个接口的方法集确实不同，这是两种模式最本质的差别。 */
    private static void compareInterfaces() {
        section("两种模式对比");

        boolean transparentHasAdd = hasMethod(PermissionComponent.class, "add");
        boolean safeHasAdd = hasMethod(PermissionComponentSafe.class, "add");
        boolean transparentHasRemove = hasMethod(PermissionComponent.class, "remove");
        boolean safeHasRemove = hasMethod(PermissionComponentSafe.class, "remove");

        check("透明式接口有 add", transparentHasAdd);
        check("透明式接口有 remove", transparentHasRemove);
        check("安全式接口没有 add", !safeHasAdd);
        check("安全式接口没有 remove", !safeHasRemove);

        // 两边都能查子节点：这是只读操作，留在接口上是安全的
        check("两个接口都有 getChildren",
                hasMethod(PermissionComponent.class, "getChildren")
                        && hasMethod(PermissionComponentSafe.class, "getChildren"));

        // 同一棵树在两套实现下的校验结果应当一模一样
        PermissionGroup tRoot = new PermissionGroup("system", "系统管理");
        PermissionGroup tUser = new PermissionGroup("user", "用户管理");
        tUser.add(new SinglePermission("user:add", "新增用户"));
        tRoot.add(tUser);

        PermissionGroupSafe sRoot = new PermissionGroupSafe("system", "系统管理");
        PermissionGroupSafe sUser = new PermissionGroupSafe("user", "用户管理");
        sUser.add(new SinglePermissionSafe("user:add", "新增用户"));
        sRoot.add(sUser);

        boolean same = true;
        for (String code : List.of("system", "user", "user:add", "user:delete")) {
            if (tRoot.checkPermission(code) != sRoot.checkPermission(code)) {
                same = false;
            }
        }
        check("同一棵树在两套实现下校验结果一致", same);
        check("两边的路径也一致",
                tUser.getPermissionPath().equals(sUser.getPermissionPath()));
    }

    /** 看某个接口有没有声明这个方法。只统计接口自己的方法，不含从 Object 继承的。 */
    private static boolean hasMethod(Class<?> type, String name) {
        return Arrays.stream(type.getDeclaredMethods())
                .map(Method::getName)
                .anyMatch(name::equals);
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
}
