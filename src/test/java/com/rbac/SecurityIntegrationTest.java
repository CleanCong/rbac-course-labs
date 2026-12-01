package com.rbac;

import com.rbac.dao.AuditLogDao;
import com.rbac.demo.Assembly;
import com.rbac.event.EventTypes;
import com.rbac.event.listener.AuditLogListener;
import com.rbac.model.AuditLog;
import com.rbac.model.Permission;
import com.rbac.model.Role;
import com.rbac.model.User;
import com.rbac.pattern.observer.EventSubject;
import com.rbac.security.audit.SecurityAuditEvent;
import com.rbac.security.exception.AuthenticationRequiredException;
import com.rbac.security.proxy.PermissionCheckSupport;
import com.rbac.security.proxy.UserPermissionCheckProxy;
import com.rbac.service.PermissionService;
import com.rbac.service.RoleService;
import com.rbac.service.UserService;
import com.rbac.service.exception.PermissionDeniedException;
import com.rbac.service.support.Operator;
import com.rbac.service.support.OperatorContext;

import java.util.List;

/**
 * 实验五端到端校验：真实 RBAC 权限计算 + 实验四审计落库。
 *
 * 验证 admin/guest/未登录三种身份、权限变更后下一次调用立即生效、角色禁用后
 * 原来的允许变成拒绝，以及 SECURITY_AUDIT 记录能按类型查回。
 */
public final class SecurityIntegrationTest {

    private static int failed;

    private SecurityIntegrationTest() {
    }

    public static void main(String[] args) {
        String family = args.length > 0 ? args[0] : "sqlite";
        System.setProperty("db.current", family);
        System.out.println("=== API 安全集成校验（" + family + "）===");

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
        PermissionService permissionService = assembly.permissionService();
        AuditLogDao auditLogDao = assembly.currentFactory().createAuditLogDao();
        EventSubject subject = assembly.eventSubject();
        subject.registerListener(new AuditLogListener(auditLogDao));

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

        OperatorContext.runAs(admin, () -> {
            proxy.register(User.forRegistration("integration_admin_user", "pass1234", "ia@example.com"));
        });
        check("admin 被允许新增用户",
                OperatorContext.runAs(admin, () -> realUser.countUsersByCondition("integration_admin_user") == 1));

        OperatorContext.runAs(guestOperator, () -> {
            try {
                proxy.register(User.forRegistration("integration_guest_user", "pass1234", "ig@example.com"));
                check("guest 不应新增用户", false);
            } catch (PermissionDeniedException e) {
                check("guest 被拒绝", true);
            }
        });
        check("拒绝时业务方法没有执行",
                OperatorContext.runAs(admin, () -> realUser.countUsersByCondition("integration_guest_user") == 0));

        OperatorContext.clear();
        try {
            proxy.register(User.forRegistration("integration_anon_user", "pass1234", "ian@example.com"));
            check("未登录不应新增用户", false);
        } catch (PermissionDeniedException e) {
            check("未登录被拒绝", true);
        }

        // 给 guest 角色授予 user:read，下一次调用应立刻允许
        Permission userRead = permissionService.findByPermCode("user:read");
        check("种子里有 user:read", userRead != null);
        OperatorContext.runAs(admin, () -> realRole.assignPermissionsToRole(
                guestRole.getId(), List.of(userRead.getId())));
        OperatorContext.runAs(guestOperator, () -> {
            User found = proxy.findById(1L);
            check("授权后 guest 能查用户", found != null && "admin".equals(found.getUsername()));
        });

        // 禁用角色后，下一次调用应立刻拒绝（权限缓存的失效由实验三保证）
        OperatorContext.runAs(admin, () -> realRole.disableRole(guestRole.getId()));
        OperatorContext.runAs(guestOperator, () -> {
            try {
                proxy.findById(1L);
                check("角色禁用后 guest 不应再查用户", false);
            } catch (PermissionDeniedException e) {
                check("角色禁用后权限立刻收回", true);
            }
        });

        // 身份有效性：禁用用户之后，旧上下文不能再访问；重新启用后恢复
        Role readerRole = OperatorContext.runAs(admin,
                () -> realRole.createRole(new Role("READER", "只读用户")));
        User reader = OperatorContext.runAs(admin,
                () -> realUser.register(User.forRegistration("reader", "reader123", "reader@example.com")));
        OperatorContext.runAs(admin,
                () -> realUser.assignRolesToUser(reader.getId(), List.of(readerRole.getId())));
        OperatorContext.runAs(admin, () -> realRole.assignPermissionsToRole(
                readerRole.getId(), List.of(userRead.getId())));
        Operator readerOperator = new Operator(reader.getId(), reader.getUsername());

        check("启用状态下的 reader 能查用户",
                OperatorContext.runAs(readerOperator, () -> proxy.findById(1L) != null));

        OperatorContext.runAs(admin, () -> realUser.disableUser(reader.getId()));
        OperatorContext.runAs(readerOperator, () -> {
            try {
                proxy.findById(1L);
                check("禁用后旧上下文不应再能访问", false);
            } catch (AuthenticationRequiredException e) {
                check("禁用后旧上下文被拒绝", true);
            }
        });
        check("禁用用户的越权尝试有审计", auditLogDao.findByType(EventTypes.SECURITY_AUDIT, 200).stream()
                .anyMatch(log -> "reader".equals(log.getOperatorName())
                        && log.getDetails() != null
                        && log.getDetails().contains("result=" + SecurityAuditEvent.RESULT_UNAUTHENTICATED)
                        && log.getDetails().contains("账号已被禁用")));

        OperatorContext.runAs(admin, () -> realUser.enableUser(reader.getId()));
        check("重新启用后恢复访问",
                OperatorContext.runAs(readerOperator, () -> proxy.findById(1L) != null));

        List<AuditLog> logs = auditLogDao.findByType(EventTypes.SECURITY_AUDIT, 200);
        long allowed = logs.stream().filter(log -> log.getDetails() != null
                && log.getDetails().contains("result=" + SecurityAuditEvent.RESULT_ALLOWED)).count();
        long denied = logs.stream().filter(log -> log.getDetails() != null
                && log.getDetails().contains("result=" + SecurityAuditEvent.RESULT_DENIED)).count();
        long unauthenticated = logs.stream().filter(log -> log.getDetails() != null
                && log.getDetails().contains("result=" + SecurityAuditEvent.RESULT_UNAUTHENTICATED)).count();
        check("审计记录包含 ALLOWED", allowed > 0);
        check("审计记录包含 DENIED", denied > 0);
        check("审计记录包含 UNAUTHENTICATED", unauthenticated > 0);
        List<AuditLog> anonymousLogs = logs.stream()
                .filter(log -> log.getOperatorId() == null)
                .toList();
        check("未登录审计的操作人为 anonymous", !anonymousLogs.isEmpty()
                && anonymousLogs.stream().allMatch(log -> "anonymous".equals(log.getOperatorName())));
        check("guest 被拒绝的审计带 guest 身份", logs.stream()
                .filter(log -> log.getDetails() != null && log.getDetails().contains("DENIED"))
                .anyMatch(log -> "guest".equals(log.getOperatorName())));

        OperatorContext.clear();
    }

    private static void check(String name, boolean ok) {
        if (!ok) {
            failed++;
        }
        System.out.println((ok ? "[通过] " : "[失败] ") + name);
    }
}
