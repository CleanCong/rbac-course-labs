package com.rbac.demo;

import com.rbac.pattern.composite.PermissionComponent;
import com.rbac.pattern.composite.PermissionComponentSafe;
import com.rbac.pattern.composite.PermissionGroup;
import com.rbac.pattern.composite.PermissionGroupSafe;
import com.rbac.pattern.composite.SinglePermission;
import com.rbac.pattern.composite.SinglePermissionSafe;

import java.lang.reflect.Method;

/**
 * 透明式与安全式的客户端对比演示。
 *
 * 手册给的两段示例代码是分开的，这里把它们并排跑一遍，让差异落在输出上而不是嘴上：
 * 同一件事（往树上挂一个子节点），透明式一行写完，安全式必须转型。
 *
 * 这个类不连数据库，用的是内存里搭的小树，所以运行不需要任何数据库。
 */
public final class CompositeClient {

    private static int passed;
    private static int failed;

    private CompositeClient() {
    }

    /** 入口：依次跑透明式、安全式，最后用反射确认两个接口的方法集确实不同。 */
    public static void main(String[] args) {
        System.out.println("=== 组合模式客户端对比 ===");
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

    /**
     * 透明式客户端。
     *
     * 全程只出现 PermissionComponent 这一个类型，没有 instanceof，也不需要知道
     * 手里到底是叶子还是组。代价体现在最后一段：叶子身上也有 add 方法，只是调用会抛异常。
     */
    private static void transparent() {
        title("透明式：一份代码走到底");

        PermissionComponent root = new PermissionGroup("system", "系统管理");
        PermissionComponent user = new PermissionGroup("user", "用户管理");
        root.add(user);
        user.add(new SinglePermission("user:add", "新增用户"));
        user.add(new SinglePermission("user:read", "查看用户"));

        PermissionComponent role = new PermissionGroup("role", "角色管理");
        root.add(role);
        role.add(new SinglePermission("role:assign", "分配角色权限"));

        // 三类调用写法完全一样，客户端不知道也不需要知道对方是组还是叶子
        check("检查 user:add → true", root.checkPermission("user:add"));
        check("检查组节点 user 本身 → true", root.checkPermission("user"));
        check("检查不存在的码 → false", !root.checkPermission("user:drop"));
        check("节点数为 6（2 组 + 1 组 + 3 叶子）", root.collectCodes().size() == 6);

        // 代价：叶子身上能调到 add，直到运行期才报错
        PermissionComponent leaf = new SinglePermission("report:read", "查看报表");
        boolean rejected = false;
        try {
            leaf.add(new SinglePermission("x", "x"));
        } catch (UnsupportedOperationException e) {
            rejected = true;
        }
        check("叶子调用 add 在运行期抛异常（透明式的代价）", rejected);
        check("叶子的 getChildren 返回空列表，不是 null", leaf.getChildren().isEmpty());
    }

    /**
     * 安全式客户端。
     *
     * 接口上没有 add，所以往树上挂东西必须先把类型转成 PermissionGroupSafe。
     * 那一行转型就是安全式的代价，换来的是叶子身上根本没有这个方法。
     */
    private static void safe() {
        title("安全式：想加子节点必须转型");

        PermissionGroupSafe root = new PermissionGroupSafe("system", "系统管理");
        PermissionGroupSafe user = new PermissionGroupSafe("user", "用户管理");
        root.add(user);
        user.add(new SinglePermissionSafe("user:add", "新增用户"));
        user.add(new SinglePermissionSafe("user:read", "查看用户"));

        // 用接口类型接收之后，add 就调不到了，必须先转回组
        PermissionComponentSafe asInterface = root;
        check("接口引用查权限照常", asInterface.checkPermission("user:add"));

        boolean mustCast = false;
        for (Method method : PermissionComponentSafe.class.getMethods()) {
            if ("add".equals(method.getName())) {
                mustCast = true;
            }
        }
        check("安全式接口上没有 add 方法（所以要转型）", !mustCast);

        // 这一段就是转型本身：编译器要求先证明手里是组
        PermissionComponentSafe leaf = new SinglePermissionSafe("report:read", "查看报表");
        check("叶子在安全式里没有 add 可调，也不需要抛异常",
                leaf.getChildren().isEmpty());
        // 这棵树没有 role 分支，一共四个节点：system、user、user:add、user:read
        check("安全式节点数为 4（2 组 + 2 叶子）", root.collectCodes().size() == 4);
    }

    /** 两个接口的方法集对比，用反射列出来，比文字描述更有说服力。 */
    private static void compareInterfaces() {
        title("两个接口的差别");

        int transparentMethods = PermissionComponent.class.getMethods().length;
        int safeMethods = PermissionComponentSafe.class.getMethods().length;
        System.out.println("  透明式接口方法数: " + transparentMethods);
        System.out.println("  安全式接口方法数: " + safeMethods);

        check("透明式接口比安全式多出 add 与 remove",
                transparentMethods - safeMethods == 2);
        check("透明式有 add 与 remove",
                hasMethod(PermissionComponent.class, "add") && hasMethod(PermissionComponent.class, "remove"));
        check("安全式两者都没有",
                !hasMethod(PermissionComponentSafe.class, "add")
                        && !hasMethod(PermissionComponentSafe.class, "remove"));
    }

    /** 某个接口上是否声明了指定名字的方法。 */
    private static boolean hasMethod(Class<?> type, String name) {
        for (Method method : type.getMethods()) {
            if (name.equals(method.getName())) {
                return true;
            }
        }
        return false;
    }

    /** 分段标题。 */
    private static void title(String text) {
        System.out.println();
        System.out.println("--- " + text + " ---");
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
