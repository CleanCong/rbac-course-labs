package com.rbac;

import com.rbac.dao.AuditLogDao;
import com.rbac.demo.Assembly;
import com.rbac.event.BusinessEvent;
import com.rbac.event.EventTypes;
import com.rbac.event.UserLoginEvent;
import com.rbac.event.listener.AlertListener;
import com.rbac.event.listener.AuditLogListener;
import com.rbac.event.support.EventDetails;
import com.rbac.model.AuditLog;
import com.rbac.model.Role;
import com.rbac.model.User;
import com.rbac.pattern.observer.BusinessEventListener;
import com.rbac.pattern.observer.BusinessEventSubject;
import com.rbac.service.RoleService;
import com.rbac.service.UserService;
import com.rbac.service.exception.RoleNotFoundException;
import com.rbac.service.exception.UserNotFoundException;
import com.rbac.service.support.Operator;
import com.rbac.service.support.OperatorContext;
import com.rbac.pattern.observer.EventSubject;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 实验四的同步通知校验。
 *
 * 用法：ObserverTest [sqlite|mysql]，不传参默认 sqlite。
 * 覆盖三块：主题本身的注册/注销/异常隔离、业务方法是否在正确时机发事件、
 * 审计与告警监听器是否按事件内容做出正确反应。
 */
public final class ObserverTest {

    private static int failed;

    private ObserverTest() {
    }

    public static void main(String[] args) {
        String family = args.length > 0 && args[0] != null && !args[0].trim().isEmpty()
                ? args[0].trim()
                : "sqlite";
        System.setProperty("db.current", family);
        System.out.println("=== 观察者模式与业务事件校验（" + family + "）===");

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
        UserService userService = assembly.userService();
        RoleService roleService = assembly.roleService();
        AuditLogDao auditLogDao = assembly.currentFactory().createAuditLogDao();

        // 先在独立主题上验观察者模式本身，不碰数据库，计数不会被审计与告警干扰
        coreSubject();

        EventSubject subject = assembly.eventSubject();
        CountingListener counter = new CountingListener();
        AlertListener alert = new AlertListener();
        subject.registerListener(counter);
        subject.registerListener(new AuditLogListener(auditLogDao));
        subject.registerListener(alert);
        check("三个监听器登记成功", subject instanceof BusinessEventSubject
                && ((BusinessEventSubject) subject).listenerCount() == 3);

        // 登录成功与失败
        User alice = userService.login("alice", "password");
        check("登录成功发布 LOGIN_SUCCESS", counter.count(EventTypes.LOGIN_SUCCESS) == 1);
        check("登录成功不告警", alert.getAlertCount() == 0);

        for (int i = 1; i <= 2; i++) {
            try {
                userService.login("alice", "wrong" + i);
            } catch (Exception expected) {
                // 预期失败
            }
        }
        check("两次失败发布两条 LOGIN_FAILURE", counter.count(EventTypes.LOGIN_FAILURE) == 2);
        check("未到阈值不告警", alert.getAlertCount() == 0);

        try {
            userService.login("alice", "wrong3");
        } catch (Exception expected) {
            // 预期失败
        }
        check("第三次失败触发告警", alert.getAlertCount() == 1);
        check("alice 的失败计数为 3", alert.failureCount("alice") == 3);

        userService.login("alice", "password");
        check("成功登录后失败计数清零", alert.failureCount("alice") == 0);

        try {
            userService.login("nobody", "whatever");
        } catch (UserNotFoundException expected) {
            // 预期失败
        }
        check("用户不存在也发布失败事件", counter.count(EventTypes.LOGIN_FAILURE) == 4);

        // 审计落库：一条事件对应一行，字段与事件内容一致
        check("审计条数等于事件条数", auditLogDao.countAll() == counter.total());
        AuditLog unknownLogin = auditLogDao.findByType(EventTypes.LOGIN_FAILURE, 1).get(0);
        check("未知用户的 operator_id 为空", unknownLogin.getOperatorId() == null);
        check("审计详情带失败原因", unknownLogin.getDetails() != null
                && unknownLogin.getDetails().contains("reason=用户不存在"));

        // 角色事件：创建、授权、分配、删除，操作人都来自上下文
        Operator admin = new Operator(1L, "admin");
        Role role = OperatorContext.runAs(admin,
                () -> roleService.createRole(new Role("OBSERVER_ROLE", "观察者测试角色")));
        check("创建角色发布 ROLE_CREATE", counter.count(EventTypes.ROLE_CREATE) == 1);
        check("runAs 结束后上下文已恢复", OperatorContext.current() == null);

        AuditLog created = auditLogDao.findByType(EventTypes.ROLE_CREATE, 1).get(0);
        check("创建角色事件带操作人", "admin".equals(created.getOperatorName()));
        check("创建角色事件带角色名", created.getDetails() != null
                && created.getDetails().contains("roleName=OBSERVER_ROLE"));

        int beforePermissionAlert = alert.getAlertCount();
        OperatorContext.runAs(admin, () -> roleService.assignPermissionsToRole(
                role.getId(), List.of(2L, 10L, 13L), List.of()));
        check("授权发布 PERMISSION_ASSIGN", counter.count(EventTypes.PERMISSION_ASSIGN) == 1);
        check("敏感权限触发告警", alert.getAlertCount() == beforePermissionAlert + 1);

        AuditLog permissionLog = auditLogDao.findByType(EventTypes.PERMISSION_ASSIGN, 1).get(0);
        check("授权事件带权限码", permissionLog.getDetails() != null
                && permissionLog.getDetails().contains("role:assign")
                && permissionLog.getDetails().contains("perm:assign"));

        User target = userService.register(
                User.forRegistration("observer_user", "pass1234", "observer@example.com"));
        OperatorContext.runAs(admin, () -> userService.assignRolesToUser(
                target.getId(), List.of(role.getId())));
        check("分配角色发布 ROLE_ASSIGN", counter.count(EventTypes.ROLE_ASSIGN) == 1);
        AuditLog assignLog = auditLogDao.findByType(EventTypes.ROLE_ASSIGN, 1).get(0);
        check("分配角色事件带目标用户", assignLog.getDetails() != null
                && assignLog.getDetails().contains("targetUsername=observer_user"));
        check("分配角色事件的操作人是 admin", "admin".equals(assignLog.getOperatorName()));

        int beforeDeleteAlert = alert.getAlertCount();
        OperatorContext.runAs(admin, () -> roleService.deleteRole(role.getId()));
        check("删除角色发布 ROLE_DELETE", counter.count(EventTypes.ROLE_DELETE) == 1);
        check("删除角色触发告警", alert.getAlertCount() == beforeDeleteAlert + 1);
        AuditLog deleteLog = auditLogDao.findByType(EventTypes.ROLE_DELETE, 1).get(0);
        check("删除事件保留了角色名快照", deleteLog.getDetails() != null
                && deleteLog.getDetails().contains("roleName=OBSERVER_ROLE"));

        // 校验阶段就失败的操作不应产生事件
        int assignBefore = counter.count(EventTypes.ROLE_ASSIGN);
        try {
            userService.assignRolesToUser(target.getId(), List.of(9999L));
        } catch (RoleNotFoundException expected) {
            // 预期失败
        }
        check("失败的操作不发布成功事件", counter.count(EventTypes.ROLE_ASSIGN) == assignBefore);

        // 注销后计数不再增长，但审计监听器仍在工作
        long auditBefore = auditLogDao.countAll();
        int countBefore = counter.total();
        subject.unregisterListener(counter);
        userService.login("alice", "password");
        check("注销后监听器收不到事件", counter.total() == countBefore);
        check("注销一个监听器不影响其他监听器", auditLogDao.countAll() == auditBefore + 1);
        check("监听器数变为 2", ((BusinessEventSubject) subject).listenerCount() == 2);

        // details 编码：分隔符必须被转义
        String encoded = EventDetails.encode(Map.of(
                "reason", "密码错误;请重试",
                "note", "a=b"));
        check("details 转义分号", encoded.contains("\\;"));
        check("details 转义等号", encoded.contains("\\="));
    }

    /** 主题本身的行为，不依赖数据库。 */
    private static void coreSubject() {
        BusinessEventSubject subject = new BusinessEventSubject();
        CountingListener counter = new CountingListener();
        subject.registerListener(counter);
        subject.registerListener(counter);
        check("重复注册同一个监听器只保留一份", subject.listenerCount() == 1);

        subject.notifyListeners(new UserLoginEvent(EventTypes.LOGIN_SUCCESS, "unit", 1L, "tester"));
        check("通知能到达监听器", counter.count(EventTypes.LOGIN_SUCCESS) == 1);

        subject.registerListener(event -> {
            throw new IllegalStateException("模拟监听器异常");
        });
        subject.notifyListeners(new UserLoginEvent(EventTypes.LOGIN_FAILURE, "unit", 1L, "tester"));
        check("单个监听器异常不影响其他监听器", counter.count(EventTypes.LOGIN_FAILURE) == 1);
        check("异常吸收后主题仍可用", subject.listenerCount() == 2);

        subject.unregisterListener(counter);
        subject.notifyListeners(new UserLoginEvent(EventTypes.LOGIN_SUCCESS, "unit", 1L, "tester"));
        check("注销后不再收到事件", counter.count(EventTypes.LOGIN_SUCCESS) == 1);
    }

    /** 记录每种事件的数量，断言用。 */
    private static final class CountingListener implements BusinessEventListener {

        private final Map<String, Integer> counts = new HashMap<>();
        private final List<BusinessEvent> events = new ArrayList<>();

        @Override
        public void onEvent(BusinessEvent event) {
            counts.merge(event.getEventType(), 1, Integer::sum);
            events.add(event);
        }

        private int count(String type) {
            Integer value = counts.get(type);
            return value == null ? 0 : value;
        }

        private int total() {
            return events.size();
        }
    }

    /** 单条断言，失败累计不中断。 */
    private static void check(String name, boolean ok) {
        if (!ok) {
            failed++;
        }
        System.out.println((ok ? "[通过] " : "[失败] ") + name);
    }
}
