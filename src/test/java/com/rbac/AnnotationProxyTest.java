package com.rbac;

import com.rbac.event.EventTypes;
import com.rbac.security.PermissionCodes;
import com.rbac.security.PermissionMapping;
import com.rbac.security.annotation.RequiresPermission;
import com.rbac.security.audit.SecurityAuditEvent;
import com.rbac.security.exception.AuthenticationRequiredException;
import com.rbac.security.secured.SecuredPermissionService;
import com.rbac.security.secured.SecuredRoleService;
import com.rbac.security.secured.SecuredUserService;
import com.rbac.service.exception.PermissionDeniedException;

import java.lang.reflect.Method;

/**
 * 注解与映射一致性校验。
 *
 * 不连数据库，验证 Secured 接口上的注解、公开方法白名单、映射表与注解是否一致，
 * 以及安全审计事件/异常的契约。PermissionMapping 类加载时已经做过一次强校验。
 */
public final class AnnotationProxyTest {

    private static int failed;

    private AnnotationProxyTest() {
    }

    public static void main(String[] args) {
        System.out.println("=== 注解与权限映射校验 ===");

        check("SecuredUserService.register 注解为 user:add", annotation(
                SecuredUserService.class, "register", com.rbac.model.User.class)
                .equals(PermissionCodes.USER_ADD));
        check("SecuredUserService.login 不声明权限",
                method(SecuredUserService.class, "login", String.class, String.class)
                        .getAnnotation(RequiresPermission.class) == null);
        check("SecuredRoleService.deleteRole 注解为 role:delete", annotation(
                SecuredRoleService.class, "deleteRole", Long.class).equals(PermissionCodes.ROLE_DELETE));
        check("SecuredPermissionService.buildPermissionTree 注解为 perm:read", annotation(
                SecuredPermissionService.class, "buildPermissionTree").equals(PermissionCodes.PERM_READ));

        check("login 是公开方法", PermissionMapping.required("UserService", "login") == null);
        check("deleteRole 映射为 role:delete",
                PermissionCodes.ROLE_DELETE.equals(PermissionMapping.required("RoleService", "deleteRole")));
        check("Secured 接口名能还原为原接口名",
                "UserService".equals(PermissionMapping.serviceName(SecuredUserService.class)));

        boolean allProtectedAnnotated = true;
        for (Method method : SecuredUserService.class.getDeclaredMethods()) {
            if ("login".equals(method.getName())) {
                continue;
            }
            if (method.getAnnotation(RequiresPermission.class) == null) {
                allProtectedAnnotated = false;
            }
        }
        check("SecuredUserService 的受保护方法都有注解", allProtectedAnnotated);

        check("未登录异常属于 PermissionDeniedException",
                PermissionDeniedException.class.isAssignableFrom(AuthenticationRequiredException.class));

        SecurityAuditEvent event = new SecurityAuditEvent("unit", null, null,
                "UserService.register", PermissionCodes.USER_ADD,
                SecurityAuditEvent.RESULT_UNAUTHENTICATED, "未登录");
        check("安全事件类型为 SECURITY_AUDIT", EventTypes.SECURITY_AUDIT.equals(event.getEventType()));
        check("未登录操作人为 anonymous", "anonymous".equals(event.getOperatorName()));
        check("事件详情带 result", SecurityAuditEvent.RESULT_UNAUTHENTICATED
                .equals(event.getDetails().get("result")));

        System.out.println(failed == 0 ? "\n全部通过" : "\n失败 " + failed + " 项");
        if (failed > 0) {
            System.exit(1);
        }
    }

    private static Method method(Class<?> type, String name, Class<?>... parameterTypes) {
        try {
            return type.getMethod(name, parameterTypes);
        } catch (NoSuchMethodException e) {
            throw new IllegalStateException("找不到方法：" + name, e);
        }
    }

    private static String annotation(Class<?> type, String name, Class<?>... parameterTypes) {
        RequiresPermission annotation = method(type, name, parameterTypes)
                .getAnnotation(RequiresPermission.class);
        return annotation == null ? "<none>" : annotation.value();
    }

    private static void check(String name, boolean ok) {
        if (!ok) {
            failed++;
        }
        System.out.println((ok ? "[通过] " : "[失败] ") + name);
    }
}
