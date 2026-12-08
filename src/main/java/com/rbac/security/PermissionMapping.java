package com.rbac.security;

import com.rbac.security.annotation.RequiresPermission;
import com.rbac.security.secured.SecuredPermissionService;
import com.rbac.security.secured.SecuredRoleService;
import com.rbac.security.secured.SecuredUserService;
import com.rbac.service.PermissionService;
import com.rbac.service.RoleService;
import com.rbac.service.UserService;

import java.lang.reflect.Method;
import java.util.Map;
import java.util.Set;

/**
 * API 端点与权限码的唯一映射表。
 *
 * key 是“接口简单名.方法名”，value 是 permissions 表里的 perm_code。
 * 静态代理只查这张表；动态代理优先读 Secured 接口上的注解，再和这张表比对，
 * 两者不一致直接在类初始化时失败。这样注解、静态代理、动态代理不会各维护一套规则。
 *
 * 类加载时会做两类校验：
 * 一是 UserService / RoleService 的每个方法，要么有映射，要么在 PublicMethods 白名单；
 * 二是 Secured 接口上每个注解的值，必须和映射表一致，受保护方法不能漏注解。
 * 漏配不是运行时才发现，而是启动就报错。
 */
public final class PermissionMapping {

    /** 接口方法到权限码的映射。 */
    private static final Map<String, String> MAPPING = Map.ofEntries(
            Map.entry("UserService.register", PermissionCodes.USER_ADD),
            Map.entry("UserService.updateUser", PermissionCodes.USER_UPDATE),
            Map.entry("UserService.deleteUser", PermissionCodes.USER_DELETE),
            Map.entry("UserService.disableUser", PermissionCodes.USER_UPDATE),
            Map.entry("UserService.enableUser", PermissionCodes.USER_UPDATE),
            Map.entry("UserService.findById", PermissionCodes.USER_READ),
            Map.entry("UserService.findUsersByCondition", PermissionCodes.USER_READ),
            Map.entry("UserService.countUsersByCondition", PermissionCodes.USER_READ),
            Map.entry("UserService.assignRolesToUser", PermissionCodes.PERM_ASSIGN),
            Map.entry("UserService.getUserRoles", PermissionCodes.USER_READ),
            Map.entry("UserService.getUserPermissionCodes", PermissionCodes.USER_READ),
            Map.entry("UserService.hasPermission", PermissionCodes.USER_READ),

            Map.entry("RoleService.createRole", PermissionCodes.ROLE_ADD),
            Map.entry("RoleService.updateRole", PermissionCodes.ROLE_UPDATE),
            Map.entry("RoleService.deleteRole", PermissionCodes.ROLE_DELETE),
            Map.entry("RoleService.findById", PermissionCodes.ROLE_READ),
            Map.entry("RoleService.findByRoleName", PermissionCodes.ROLE_READ),
            Map.entry("RoleService.findAll", PermissionCodes.ROLE_READ),
            Map.entry("RoleService.findRolesByCondition", PermissionCodes.ROLE_READ),
            Map.entry("RoleService.countRolesByCondition", PermissionCodes.ROLE_READ),
            Map.entry("RoleService.disableRole", PermissionCodes.ROLE_UPDATE),
            Map.entry("RoleService.enableRole", PermissionCodes.ROLE_UPDATE),
            Map.entry("RoleService.assignPermissionsToRole", PermissionCodes.ROLE_ASSIGN),
            Map.entry("RoleService.getRolePermissions", PermissionCodes.ROLE_READ),

            Map.entry("PermissionService.buildPermissionTree", PermissionCodes.PERM_READ),
            Map.entry("PermissionService.buildPermissionTreeSafe", PermissionCodes.PERM_READ)
    );

    static {
        validateCoverage(UserService.class, "UserService");
        validateCoverage(RoleService.class, "RoleService");
        validateAnnotations(SecuredUserService.class, "UserService");
        validateAnnotations(SecuredRoleService.class, "RoleService");
        validateAnnotations(SecuredPermissionService.class, "PermissionService");
    }

    /** 工具类，不需要实例。 */
    private PermissionMapping() {
    }

    /**
     * 取一个方法所需的权限码。
     *
     * 公开方法返回 null，表示不需要校验；受保护方法没有映射时抛配置异常，
     * 不返回 null 让调用方猜。这个方法给静态代理用。
     */
    public static String required(String serviceName, String methodName) {
        if (PublicMethods.contains(serviceName, methodName)) {
            return null;
        }
        String code = MAPPING.get(serviceName + "." + methodName);
        if (code == null) {
            throw new IllegalStateException("没有为 " + serviceName + "." + methodName
                    + " 配置权限映射，也不是公开方法");
        }
        return code;
    }

    /** 查映射，不抛异常；公开方法或未配置都返回 null。动态代理用它和注解做比对。 */
    public static String lookup(String serviceName, String methodName) {
        if (PublicMethods.contains(serviceName, methodName)) {
            return null;
        }
        return MAPPING.get(serviceName + "." + methodName);
    }

    /** 把 SecuredXxxService 的简单名还原成 XxxService，映射表只认原接口名。 */
    public static String serviceName(Class<?> type) {
        String simple = type.getSimpleName();
        return simple.startsWith("Secured") ? simple.substring("Secured".length()) : simple;
    }

    /** 校验原接口的每个方法都有映射或属于公开方法。 */
    private static void validateCoverage(Class<?> serviceType, String serviceName) {
        for (Method method : serviceType.getMethods()) {
            if (PublicMethods.contains(serviceName, method.getName())) {
                continue;
            }
            String key = serviceName + "." + method.getName();
            if (!MAPPING.containsKey(key)) {
                throw new IllegalStateException("权限映射不完整，缺少 " + key);
            }
        }
    }

    /** 校验 Secured 接口的注解：受保护方法必须有注解，且和映射表一致。 */
    private static void validateAnnotations(Class<?> securedType, String serviceName) {
        for (Method method : securedType.getDeclaredMethods()) {
            RequiresPermission annotation = method.getAnnotation(RequiresPermission.class);
            boolean isPublic = PublicMethods.contains(serviceName, method.getName());
            if (isPublic) {
                if (annotation != null) {
                    throw new IllegalStateException("公开方法不应声明权限：" + serviceName + "." + method.getName());
                }
                continue;
            }
            if (annotation == null) {
                throw new IllegalStateException("受保护方法缺少 @RequiresPermission："
                        + serviceName + "." + method.getName());
            }
            String mapped = MAPPING.get(serviceName + "." + method.getName());
            if (mapped == null) {
                throw new IllegalStateException("注解方法没有映射：" + serviceName + "." + method.getName());
            }
            if (!mapped.equals(annotation.value())) {
                throw new IllegalStateException("注解与映射不一致：" + serviceName + "."
                        + method.getName() + "，注解 " + annotation.value() + "，映射 " + mapped);
            }
        }
    }
}
