package com.rbac.demo;

import com.rbac.dao.AuditLogDao;
import com.rbac.event.EventTypes;
import com.rbac.event.listener.AuditLogListener;
import com.rbac.event.listener.ConsoleLogListener;
import com.rbac.model.AuditLog;
import com.rbac.model.Role;
import com.rbac.model.User;
import com.rbac.pattern.observer.EventSubject;
import com.rbac.security.audit.SecurityAuditEvent;
import com.rbac.security.proxy.DynamicPermissionProxyFactory;
import com.rbac.security.proxy.LoggingProxy;
import com.rbac.security.proxy.PermissionCheckSupport;
import com.rbac.security.proxy.RolePermissionCheckProxy;
import com.rbac.security.proxy.UserPermissionCheckProxy;
import com.rbac.security.secured.SecuredPermissionService;
import com.rbac.security.secured.SecuredRoleService;
import com.rbac.security.secured.SecuredUserService;
import com.rbac.service.PermissionService;
import com.rbac.service.RoleService;
import com.rbac.service.UserService;
import com.rbac.service.exception.PermissionDeniedException;
import com.rbac.security.exception.AuthenticationRequiredException;
import com.rbac.service.support.Operator;
import com.rbac.service.support.OperatorContext;

import java.util.List;

/**
 * 实验五客户端：API 安全控制与代理模式演示。
 *
 * 用法：SecurityClient [sqlite|mysql]，不传参默认 sqlite。
 *
 * 演示四段：静态代理、动态代理、代理链与注解、审计结果。guest 由 admin 创建，
 * 绑定一个没有任何权限的 GUEST 角色，不用种子里已禁用的 bob。
 */
public final class SecurityClient {

    private static int failed;

    private SecurityClient() {
    }

    public static void main(String[] args) {
        String family = args.length > 0 && args[0] != null && !args[0].trim().isEmpty()
                ? args[0].trim()
                : "sqlite";
        System.setProperty("db.current", family);
        System.out.println("=== 实验五：API 安全控制与代理模式（" + family + "）===");

        Assembly assembly = Assembly.bootstrap();
        try {
            assembly.resetSchema();
            run(assembly);
        } finally {
            assembly.close();
        }
        System.out.println(failed == 0 ? "\n演示结束，全部检查通过" : "\n演示结束，失败 " + failed + " 项");
        if (failed > 0) {
            System.exit(1);
        }
    }

    private static void run(Assembly assembly) {
        UserService realUser = assembly.userService();
        RoleService realRole = assembly.roleService();
        PermissionService realPermission = assembly.permissionService();
        EventSubject subject = assembly.eventSubject();
        AuditLogDao auditLogDao = assembly.currentFactory().createAuditLogDao();

        Operator admin = new Operator(1L, "admin");

        // guest 由 admin 创建，绑定空权限角色，保证“已登录但无权限”的场景可复现
        Role guestRole = OperatorContext.runAs(admin,
                () -> realRole.createRole(new Role("GUEST", "访客，不授予任何权限")));
        User guest = OperatorContext.runAs(admin,
                () -> realUser.register(User.forRegistration("guest", "guest123", "guest@example.com")));
        OperatorContext.runAs(admin,
                () -> realUser.assignRolesToUser(guest.getId(), List.of(guestRole.getId())));
        Operator guestOperator = new Operator(guest.getId(), guest.getUsername());

        // 审计监听器在准备数据之后注册，后面的 SECURITY_AUDIT 查询只包含安全事件
        subject.registerListener(new AuditLogListener(auditLogDao));
        subject.registerListener(new ConsoleLogListener());

        PermissionCheckSupport support = new PermissionCheckSupport(realUser, subject);

        UserService staticUser = new UserPermissionCheckProxy(realUser, support);
        RoleService staticRole = new RolePermissionCheckProxy(realRole, support);
        UserService staticChain = LoggingProxy.create(UserService.class, staticUser);

        SecuredUserService dynamicUser = DynamicPermissionProxyFactory.createProxy(
                SecuredUserService.class, realUser, support);
        SecuredRoleService dynamicRole = DynamicPermissionProxyFactory.createProxy(
                SecuredRoleService.class, realRole, support);
        SecuredPermissionService dynamicPermission = DynamicPermissionProxyFactory.createProxy(
                SecuredPermissionService.class, realPermission, support);
        SecuredUserService dynamicChain = LoggingProxy.create(SecuredUserService.class, dynamicUser);

        section("1. 静态代理：admin 新增用户");
        OperatorContext.runAs(admin, () -> {
            User created = staticUser.register(
                    User.forRegistration("static_admin_user", "pass1234", "static_admin@example.com"));
            System.out.println("创建成功：" + created.getUsername());
        });
        check("admin 静态代理创建的用户已落库",
                OperatorContext.runAs(admin,
                        () -> realUser.countUsersByCondition("static_admin_user") == 1));

        section("2. 静态代理：guest 新增用户被拒绝");
        OperatorContext.runAs(guestOperator, () -> {
            try {
                staticUser.register(
                        User.forRegistration("static_guest_user", "pass1234", "static_guest@example.com"));
                check("guest 不应创建成功", false);
            } catch (PermissionDeniedException e) {
                System.out.println("拒绝原因：" + e.getMessage());
                check("guest 被权限代理拦截", true);
            }
        });
        check("guest 的用户没有落库",
                OperatorContext.runAs(admin, () -> realUser.countUsersByCondition("static_guest_user") == 0));

        section("3. 静态代理：未登录新增用户被拒绝");
        OperatorContext.clear();
        try {
            staticUser.register(User.forRegistration("anonymous_user", "pass1234", "anon@example.com"));
            check("未登录不应创建成功", false);
        } catch (AuthenticationRequiredException e) {
            System.out.println("拒绝原因：" + e.getMessage());
            check("未登录被识别为认证缺失", true);
        } catch (PermissionDeniedException e) {
            check("未登录应抛 AuthenticationRequiredException", false);
        }

        section("4. login 是公开方法");
        User logged = staticUser.login("admin", "password");
        check("未登录也能调用 login", logged != null && "admin".equals(logged.getUsername()));

        section("5. 动态代理：admin 与 guest 的对比");
        OperatorContext.runAs(admin, () -> {
            User created = dynamicUser.register(
                    User.forRegistration("dynamic_admin_user", "pass1234", "dynamic_admin@example.com"));
            System.out.println("动态代理创建成功：" + created.getUsername());
        });
        check("admin 动态代理创建的用户已落库",
                OperatorContext.runAs(admin,
                        () -> realUser.countUsersByCondition("dynamic_admin_user") == 1));

        OperatorContext.runAs(guestOperator, () -> {
            try {
                dynamicUser.register(
                        User.forRegistration("dynamic_guest_user", "pass1234", "dynamic_guest@example.com"));
                check("guest 动态代理不应成功", false);
            } catch (PermissionDeniedException e) {
                System.out.println("动态代理拒绝：" + e.getMessage());
                check("guest 动态代理被拦截", true);
            }
        });

        section("6. 角色代理与代理链");
        OperatorContext.runAs(admin, () -> {
            staticRole.assignPermissionsToRole(guestRole.getId(), List.of());
            System.out.println("admin 通过静态角色代理清空了 GUEST 的权限");
        });
        OperatorContext.runAs(guestOperator, () -> {
            try {
                staticRole.assignPermissionsToRole(guestRole.getId(), List.of());
                check("guest 不应有 role:assign", false);
            } catch (PermissionDeniedException e) {
                check("guest 角色分配被拦截", true);
            }
        });

        OperatorContext.runAs(admin, () -> {
            staticChain.findById(guest.getId());
            System.out.println("admin 通过静态代理链读取用户成功");
        });
        check("静态代理链可用", true);

        OperatorContext.runAs(admin, () -> {
            dynamicRole.assignPermissionsToRole(guestRole.getId(), List.of());
            System.out.println("admin 通过动态角色代理清空 GUEST 权限");
        });
        OperatorContext.runAs(guestOperator, () -> {
            try {
                dynamicRole.assignPermissionsToRole(guestRole.getId(), List.of());
                check("guest 不应有动态 role:assign", false);
            } catch (PermissionDeniedException e) {
                check("guest 动态角色分配被拦截", true);
            }
        });

        OperatorContext.runAs(guestOperator, () -> {
            try {
                dynamicChain.findById(guest.getId());
                check("guest 不应读到用户详情", false);
            } catch (PermissionDeniedException e) {
                check("日志 + 动态代理链拦截成功", true);
            }
        });

        section("7. 动态代理覆盖 PermissionService.buildPermissionTree");
        OperatorContext.runAs(admin, () -> {
            dynamicPermission.buildPermissionTree();
            System.out.println("admin 通过动态代理建树成功");
        });
        check("admin 建树被允许", true);
        OperatorContext.runAs(guestOperator, () -> {
            try {
                dynamicPermission.buildPermissionTree();
                check("guest 不应有 perm:read", false);
            } catch (PermissionDeniedException e) {
                check("guest 建树被拦截", true);
            }
        });

        section("8. 安全审计结果");
        List<AuditLog> securityLogs = auditLogDao.findByType(EventTypes.SECURITY_AUDIT, 100);
        long allowed = securityLogs.stream()
                .filter(log -> log.getDetails() != null && log.getDetails().contains("result="
                        + SecurityAuditEvent.RESULT_ALLOWED))
                .count();
        long denied = securityLogs.stream()
                .filter(log -> log.getDetails() != null && log.getDetails().contains("result="
                        + SecurityAuditEvent.RESULT_DENIED))
                .count();
        long unauthenticated = securityLogs.stream()
                .filter(log -> log.getDetails() != null && log.getDetails().contains("result="
                        + SecurityAuditEvent.RESULT_UNAUTHENTICATED))
                .count();
        System.out.println("安全审计共 " + securityLogs.size() + " 条：ALLOWED=" + allowed
                + "，DENIED=" + denied + "，UNAUTHENTICATED=" + unauthenticated);
        securityLogs.stream().limit(5).forEach(log ->
                System.out.println("  #" + log.getId() + " " + log.getDetails()));
        check("记录 ALLOWED", allowed > 0);
        check("记录 DENIED", denied > 0);
        check("记录 UNAUTHENTICATED", unauthenticated > 0);
        check("匿名审计的操作人为 anonymous", securityLogs.stream()
                .filter(log -> log.getDetails() != null && log.getDetails().contains("UNAUTHENTICATED"))
                .allMatch(log -> "anonymous".equals(log.getOperatorName())));

        OperatorContext.clear();
    }

    private static void section(String title) {
        System.out.println("\n--- " + title + " ---");
    }

    private static void check(String name, boolean ok) {
        if (!ok) {
            failed++;
        }
        System.out.println((ok ? "[通过] " : "[失败] ") + name);
    }
}
