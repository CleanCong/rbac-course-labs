package com.rbac;

import com.rbac.demo.Assembly;
import com.rbac.event.listener.AuditLogListener;
import com.rbac.model.Role;
import com.rbac.model.User;
import com.rbac.pattern.observer.EventSubject;
import com.rbac.security.exception.AuthenticationRequiredException;
import com.rbac.security.proxy.PermissionCheckSupport;
import com.rbac.security.proxy.RolePermissionCheckProxy;
import com.rbac.security.proxy.UserPermissionCheckProxy;
import com.rbac.service.RoleService;
import com.rbac.service.UserService;
import com.rbac.service.exception.PermissionDeniedException;
import com.rbac.service.support.Operator;
import com.rbac.service.support.OperatorContext;

import java.util.List;

/**
 * 静态代理校验。
 *
 * 验证代理实现原接口、构造器接收真实对象、授权成功/失败、未登录、login 免检，
 * 以及拒绝时真实业务方法没有被调用（用用户名是否落库判断）。
 */
public final class StaticProxyTest {

    private static int failed;

    private StaticProxyTest() {
    }

    public static void main(String[] args) {
        String family = args.length > 0 ? args[0] : "sqlite";
        System.setProperty("db.current", family);
        System.out.println("=== 静态代理校验（" + family + "）===");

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
        UserService proxy = new UserPermissionCheckProxy(realUser, support);
        RoleService roleProxy = new RolePermissionCheckProxy(realRole, support);

        check("代理实现了 UserService 接口", proxy instanceof UserService);
        check("代理实现了 RoleService 接口", roleProxy instanceof RoleService);

        OperatorContext.runAs(admin, () -> {
            proxy.register(User.forRegistration("static_admin_user", "pass1234", "sa@example.com"));
            check("admin 新增用户成功", true);
        });
        check("admin 创建的用户已落库",
                OperatorContext.runAs(admin, () -> realUser.countUsersByCondition("static_admin_user") == 1));

        OperatorContext.runAs(guestOperator, () -> {
            try {
                proxy.register(User.forRegistration("static_guest_user", "pass1234", "sg@example.com"));
                check("guest 不应创建成功", false);
            } catch (PermissionDeniedException e) {
                check("guest 被拒绝", true);
            }
        });
        check("拒绝时真实方法没有被调用",
                OperatorContext.runAs(admin, () -> realUser.countUsersByCondition("static_guest_user") == 0));

        OperatorContext.clear();
        try {
            proxy.register(User.forRegistration("static_anon_user", "pass1234", "anon@example.com"));
            check("未登录不应创建成功", false);
        } catch (AuthenticationRequiredException e) {
            check("未登录抛 AuthenticationRequiredException", true);
        }

        User logged = proxy.login("admin", "password");
        check("login 未登录也能放行", logged != null && "admin".equals(logged.getUsername()));

        OperatorContext.runAs(guestOperator, () -> {
            try {
                roleProxy.findAll();
                check("guest 不应查询角色", false);
            } catch (PermissionDeniedException e) {
                check("guest 查询角色被拒绝", true);
            }
        });
        OperatorContext.runAs(admin, () -> {
            roleProxy.findAll();
            check("admin 查询角色成功", true);
        });
    }

    private static void check(String name, boolean ok) {
        if (!ok) {
            failed++;
        }
        System.out.println((ok ? "[通过] " : "[失败] ") + name);
    }
}
