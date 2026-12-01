package com.rbac;

import com.rbac.event.BusinessEvent;
import com.rbac.event.EventTypes;
import com.rbac.model.User;
import com.rbac.model.UserStatus;
import com.rbac.pattern.observer.BusinessEventSubject;
import com.rbac.security.PermissionCodes;
import com.rbac.security.PermissionMapping;
import com.rbac.security.annotation.RequiresPermission;
import com.rbac.security.audit.SecurityAuditEvent;
import com.rbac.security.exception.AuthenticationRequiredException;
import com.rbac.security.proxy.PermissionCheckSupport;
import com.rbac.security.secured.SecuredPermissionService;
import com.rbac.security.secured.SecuredRoleService;
import com.rbac.security.secured.SecuredUserService;
import com.rbac.service.UserService;
import com.rbac.service.exception.PermissionDeniedException;
import com.rbac.service.support.Operator;
import com.rbac.service.support.OperatorContext;

import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;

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

        // 权限查询抛异常：必须 fail-closed，并且留下 CHECK_FAILED，而不是记成 DENIED
        User active = User.forRegistration("stub_user", "pass1234", "stub@example.com");
        active.setId(9L);
        active.setStatus(UserStatus.ENABLED);
        UserService failing = (UserService) Proxy.newProxyInstance(
                UserService.class.getClassLoader(),
                new Class<?>[]{UserService.class},
                (proxyObject, invoked, invocationArgs) -> {
                    if ("findById".equals(invoked.getName())) {
                        return active;
                    }
                    if ("getUserPermissionCodes".equals(invoked.getName())) {
                        throw new IllegalStateException("模拟权限查询故障");
                    }
                    throw new UnsupportedOperationException(invoked.getName());
                });

        List<BusinessEvent> captured = new ArrayList<>();
        BusinessEventSubject subject = new BusinessEventSubject();
        subject.registerListener(captured::add);
        PermissionCheckSupport support = new PermissionCheckSupport(failing, subject);

        boolean blocked = OperatorContext.runAs(new Operator(9L, "stub_user"), () -> {
            try {
                support.checkPermission("UserService.findById", PermissionCodes.USER_READ);
                return false;
            } catch (PermissionDeniedException e) {
                return true;
            }
        });
        check("权限查询异常时 fail-closed", blocked);
        check("异常分支产生 CHECK_FAILED 审计", captured.stream().anyMatch(e ->
                e.getDetails() != null
                        && SecurityAuditEvent.RESULT_CHECK_FAILED.equals(e.getDetails().get("result"))));
        check("CHECK_FAILED 带端点与异常类型", captured.stream().anyMatch(e ->
                e.getDetails() != null
                        && "UserService.findById".equals(e.getDetails().get("endpoint"))
                        && String.valueOf(e.getDetails().get("detail")).contains("IllegalStateException")));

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
