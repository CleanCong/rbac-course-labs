package com.rbac.demo;

import com.rbac.dao.AuditLogDao;
import com.rbac.event.BusinessEvent;
import com.rbac.event.EventTypes;
import com.rbac.event.UserLoginEvent;
import com.rbac.event.listener.AlertListener;
import com.rbac.event.listener.AuditLogListener;
import com.rbac.event.listener.ConsoleLogListener;
import com.rbac.model.AuditLog;
import com.rbac.model.Role;
import com.rbac.model.User;
import com.rbac.pattern.observer.AsyncEventSubject;
import com.rbac.pattern.observer.BusinessEventListener;
import com.rbac.pattern.observer.BusinessEventSubject;
import com.rbac.pattern.observer.EventSubject;
import com.rbac.service.RoleService;
import com.rbac.service.UserService;
import com.rbac.service.support.Operator;
import com.rbac.service.support.OperatorContext;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 实验四客户端：演示业务事件从产生到审计、控制台、告警的完整链路。
 *
 * 用法：MonitorClient [sqlite|mysql]，不传参默认 sqlite。
 * 覆盖六个场景：正常登录、连续失败、权限分配、角色分配、注销监听器、异常隔离；
 * 最后加一段同步与异步的耗时对比，以及审计结果查询。
 *
 * 这个类扮演 Web 应用里“启动时装配监听器”的那段代码，不参与业务判断。
 */
public final class MonitorClient {

    private static int failed;

    private MonitorClient() {
    }

    public static void main(String[] args) {
        String family = args.length > 0 && args[0] != null && !args[0].trim().isEmpty()
                ? args[0].trim()
                : "sqlite";
        System.setProperty("db.current", family);
        System.out.println("=== 实验四：业务事件通知演示（" + family + "）===");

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
        UserService userService = assembly.userService();
        RoleService roleService = assembly.roleService();
        AuditLogDao auditLogDao = assembly.currentFactory().createAuditLogDao();
        EventSubject subject = assembly.eventSubject();

        CountingListener counter = new CountingListener();
        AlertListener alert = new AlertListener();
        ConsoleLogListener console = new ConsoleLogListener();
        subject.registerListener(counter);
        subject.registerListener(new AuditLogListener(auditLogDao));
        subject.registerListener(console);
        subject.registerListener(alert);
        System.out.println("监听器注册完成，当前数量：" + ((BusinessEventSubject) subject).listenerCount());

        Operator admin = new Operator(1L, "admin");

        section("1. 正常登录");
        User alice = userService.login("alice", "password");
        System.out.println("登录成功：" + alice.getUsername());
        check("发布 LOGIN_SUCCESS", counter.count(EventTypes.LOGIN_SUCCESS) == 1);

        section("2. 连续登录失败，触发告警");
        for (int i = 1; i <= 4; i++) {
            try {
                userService.login("alice", "wrong" + i);
            } catch (Exception expected) {
                System.out.println("第 " + i + " 次失败被拒绝：" + expected.getMessage());
            }
        }
        check("发布四条 LOGIN_FAILURE", counter.count(EventTypes.LOGIN_FAILURE) == 4);
        check("告警至少触发一次", alert.getAlertCount() >= 1);

        section("3. 权限分配，触发敏感变更告警");
        Role role = OperatorContext.runAs(admin,
                () -> roleService.createRole(new Role("MONITOR_ROLE", "监控演示角色")));
        OperatorContext.runAs(admin, () -> roleService.assignPermissionsToRole(
                role.getId(), List.of(2L, 10L, 13L), List.of()));
        System.out.println("已给角色 " + role.getRoleName() + " 分配用户组、role:assign、perm:assign");
        check("发布 PERMISSION_ASSIGN", counter.count(EventTypes.PERMISSION_ASSIGN) == 1);
        check("敏感权限触发告警", alert.getAlertCount() >= 2);

        section("4. 给用户分配角色");
        User target = userService.register(
                User.forRegistration("monitor_user", "pass1234", "monitor@example.com"));
        OperatorContext.runAs(admin, () -> userService.assignRolesToUser(
                target.getId(), List.of(role.getId())));
        userService.login("monitor_user", "pass1234");
        check("发布 ROLE_ASSIGN", counter.count(EventTypes.ROLE_ASSIGN) == 1);

        section("5. 注销控制台监听器");
        subject.unregisterListener(console);
        System.out.println("控制台监听器已注销，下面这次登录不应再出现 [事件] 开头的行");
        userService.login("alice", "password");
        check("注销后监听器数变为 3",
                ((BusinessEventSubject) subject).listenerCount() == 3);
        check("审计仍然在工作", auditLogDao.countAll() == counter.total());

        section("6. 监听器异常隔离");
        BusinessEventListener faulty = event -> {
            throw new IllegalStateException("模拟监听器异常");
        };
        subject.registerListener(faulty);
        User again = userService.login("alice", "password");
        System.out.println("故障监听器已登记，业务仍然返回成功：" + again.getUsername());
        check("监听器异常没有影响业务", again != null);
        check("其他监听器仍收到事件", counter.total() > 0);

        section("7. 同步与异步通知的耗时对比");
        compareSyncAndAsync();

        section("8. 审计结果");
        long total = auditLogDao.countAll();
        System.out.println("本次共产生 " + total + " 条审计记录，最近 5 条：");
        for (AuditLog log : auditLogDao.findRecent(5)) {
            System.out.println("  #" + log.getId() + " " + log.getEventType()
                    + " 操作人=" + log.getOperatorName() + " 详情=" + log.getDetails());
        }
        check("审计条数与事件条数一致", total == counter.total());
        check("失败登录都已入库", auditLogDao.findByType(EventTypes.LOGIN_FAILURE, 100).size() == 4);
    }

    /**
     * 同一件事走同步与异步两条路，比较“业务线程等了多久”。
     * 同步那条会真的睡 300ms；异步那条只入队，flush 之后才等到监听器跑完。
     */
    private static void compareSyncAndAsync() {
        BusinessEventSubject syncSubject = new BusinessEventSubject();
        syncSubject.registerListener(new SlowListener(300));
        long syncStart = System.nanoTime();
        syncSubject.notifyListeners(new UserLoginEvent(EventTypes.LOGIN_SUCCESS, "demo", 1L, "sync-demo"));
        long syncMillis = (System.nanoTime() - syncStart) / 1_000_000;

        BusinessEventSubject inner = new BusinessEventSubject();
        inner.registerListener(new SlowListener(300));
        AsyncEventSubject async = new AsyncEventSubject(inner, 32);
        try {
            long asyncStart = System.nanoTime();
            async.notifyListeners(new UserLoginEvent(EventTypes.LOGIN_SUCCESS, "demo", 1L, "async-demo"));
            long enqueueMillis = (System.nanoTime() - asyncStart) / 1_000_000;
            async.flush();
            long asyncTotal = (System.nanoTime() - asyncStart) / 1_000_000;
            System.out.println("同步通知耗时：" + syncMillis + "ms（业务线程等监听器）");
            System.out.println("异步入队耗时：" + enqueueMillis + "ms（业务线程立即返回）");
            System.out.println("异步总耗时：" + asyncTotal + "ms（flush 等到监听器跑完）");
            check("同步至少等待 300ms", syncMillis >= 250);
            check("异步入队明显更快", enqueueMillis < 200);
            check("异步总耗时包含监听器执行", asyncTotal >= 250);
        } finally {
            async.close();
        }
    }

    /** 输出小节标题。 */
    private static void section(String title) {
        System.out.println("\n--- " + title + " ---");
    }

    /** 单条检查，失败累计不中断。 */
    private static void check(String name, boolean ok) {
        if (!ok) {
            failed++;
        }
        System.out.println((ok ? "[通过] " : "[失败] ") + name);
    }

    /** 统计事件数量，用来核对审计条数。 */
    private static final class CountingListener implements BusinessEventListener {

        private final Map<String, Integer> counts = new HashMap<>();
        private final AtomicInteger total = new AtomicInteger();

        @Override
        public void onEvent(BusinessEvent event) {
            counts.merge(event.getEventType(), 1, Integer::sum);
            total.incrementAndGet();
        }

        private int count(String type) {
            Integer value = counts.get(type);
            return value == null ? 0 : value;
        }

        private int total() {
            return total.get();
        }
    }

    /** 睡一会儿的监听器，用来放大同步与异步的差别。 */
    private static final class SlowListener implements BusinessEventListener {

        private final long sleepMillis;

        private SlowListener(long sleepMillis) {
            this.sleepMillis = sleepMillis;
        }

        @Override
        public void onEvent(BusinessEvent event) {
            try {
                Thread.sleep(sleepMillis);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
    }
}
