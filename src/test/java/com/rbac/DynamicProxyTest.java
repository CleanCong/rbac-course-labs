package com.rbac;

import com.rbac.demo.Assembly;
import com.rbac.event.listener.AuditLogListener;
import com.rbac.model.Role;
import com.rbac.model.User;
import com.rbac.pattern.observer.EventSubject;
import com.rbac.security.proxy.DynamicPermissionProxyFactory;
import com.rbac.security.proxy.PermissionCheckSupport;
import com.rbac.security.secured.SecuredPermissionService;
import com.rbac.security.secured.SecuredRoleService;
import com.rbac.security.secured.SecuredUserService;
import com.rbac.service.PermissionService;
import com.rbac.service.RoleService;
import com.rbac.service.UserService;
import com.rbac.service.exception.BusinessException;
import com.rbac.service.exception.PermissionDeniedException;
import com.rbac.service.support.Operator;
import com.rbac.service.support.OperatorContext;

import java.util.List;

/**
 * JDK 动态代理校验。
 *
 * 重点验证三件事：Secured 接口上的注解能被读到；真实对象只实现原接口也能正确委托；
 * 业务异常经过 InvocationTargetException 后仍然是原类型。
 */
public final class DynamicProxyTest {

    private static int failed;

    private DynamicProxyTest() {
    }

    public static void main(String[] args) {
        String family = args.length > 0 ? args[0] : "sqlite";
        System.setProperty("db.current", family);
        System.out.println("=== 动态代理校验（" + family + "）===");

        Assembly assembly = Assembly.bootstrap();
        try {
            assembly.resetSchema();
            run(assembly);
        } finally {
            assembly.close();
        }
        System.out.println(failed == 0 ? "\n全部通过" : "\n失败 " + failed + " 项");
        if (failed > 0) {
            System.exit(1);
        }
    }

    private static void run(Assembly assembly) {
        UserService realUser = assembly.userService();
        RoleService realRole = assembly.roleService();
        PermissionService realPermission = assembly.permissionService();
        EventSubject subject = assembly.eventSubject();
        subject.registerListener(new AuditLogListener(assembly.currentFactory().createAuditLogDao()));

        Operator admin = new Operator(1L, "admin");
        Role guestRole = OperatorContext.runAs(admin,
                () -> realRole.createRole(new Role("GUEST", "访客，无权限")));
        User guest = OperatorContext.runAs(admin,
                () -> realUser.register(User.forRegistration("guest", "guest123", "guest@example.com")));
        OperatorContext.runAs(admin,
                () -> realUser.assignRolesToUser(guest.getId(), List.of(guestRole.getId())));
        Operator guestOperator = new Operator(guest.getId(), guest.getUsername());

        PermissionCheckSupport support = new PermissionCheckSupport(realUser, subject);
        SecuredUserService dynamicUser = DynamicPermissionProxyFactory.createProxy(
                SecuredUserService.class, realUser, support);
        SecuredPermissionService dynamicPermission = DynamicPermissionProxyFactory.createProxy(
                SecuredPermissionService.class, realPermission, support);

        OperatorContext.runAs(admin, () -> {
            dynamicUser.register(User.forRegistration("dynamic_admin_user", "pass1234", "da@example.com"));
            check("admin 动态代理成功", true);
        });
        check("动态代理创建的用户已落库",
                OperatorContext.runAs(admin, () -> realUser.countUsersByCondition("dynamic_admin_user") == 1));

        OperatorContext.runAs(guestOperator, () -> {
            try {
                dynamicUser.register(User.forRegistration("dynamic_guest_user", "pass1234", "dg@example.com"));
                check("guest 动态代理不应成功", false);
            } catch (PermissionDeniedException e) {
                check("guest 动态代理被拒绝", true);
            }
        });

        // 通过原接口调用：方法上没有注解，应当回落到 PermissionMapping
        UserService plainView = dynamicUser;
        OperatorContext.runAs(admin, () -> {
            plainView.findById(1L);
            check("通过原接口调用也能校验", true);
        });

        // 业务异常类型必须保持原样
        OperatorContext.runAs(admin, () -> {
            try {
                dynamicUser.register(User.forRegistration("dynamic_admin_user", "pass1234", "dup@example.com"));
                check("重复用户名不应成功", false);
            } catch (BusinessException e) {
                check("业务异常类型未被包装", true);
            }
        });

        OperatorContext.runAs(admin, () -> {
            dynamicPermission.buildPermissionTree();
            check("动态代理可覆盖 PermissionService", true);
        });
        OperatorContext.runAs(guestOperator, () -> {
            try {
                dynamicPermission.buildPermissionTree();
                check("guest 不应建树", false);
            } catch (PermissionDeniedException e) {
                check("guest 建树被拒绝", true);
            }
        });

        OperatorContext.runAs(admin, () -> {
            dynamicPermission.buildPermissionTreeSafe();
            check("动态代理可覆盖 buildPermissionTreeSafe", true);
        });
        OperatorContext.runAs(guestOperator, () -> {
            try {
                dynamicPermission.buildPermissionTreeSafe();
                check("guest 不应建安全式树", false);
            } catch (PermissionDeniedException e) {
                check("guest 建安全式树被拒绝", true);
            }
        });

        // 角色服务也交给动态代理，验证的不只是 UserService 一个接口
        SecuredRoleService dynamicRole = DynamicPermissionProxyFactory.createProxy(
                SecuredRoleService.class, realRole, support);
        OperatorContext.runAs(admin, () ->
                dynamicRole.createRole(new Role("DYN_SECURED_ROLE", "动态代理角色")));
        check("admin 通过动态角色代理建角色",
                OperatorContext.runAs(admin, () -> realRole.findByRoleName("DYN_SECURED_ROLE") != null));

        OperatorContext.runAs(guestOperator, () -> {
            try {
                dynamicRole.createRole(new Role("DYN_GUEST_ROLE", "不应创建"));
                check("guest 不应通过动态角色代理建角色", false);
            } catch (PermissionDeniedException e) {
                check("guest 动态角色代理被拒绝", true);
            }
        });
        check("被拒绝时角色没有落库",
                OperatorContext.runAs(admin, () -> realRole.findByRoleName("DYN_GUEST_ROLE") == null));
    }

    private static void check(String name, boolean ok) {
        if (!ok) {
            failed++;
        }
        System.out.println((ok ? "[通过] " : "[失败] ") + name);
    }
}
