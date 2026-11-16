package com.rbac.event.listener;

import com.rbac.event.BusinessEvent;
import com.rbac.event.EventTypes;
import com.rbac.pattern.observer.BusinessEventListener;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 告警监听器：发现异常行为时输出告警。
 *
 * 三类规则：
 * 一是连续登录失败，按用户名分别计数，成功登录清零；
 * 二是敏感权限变更，权限码命中配置集合就告警；
 * 三是删除角色，这类操作影响面大，直接告警。
 *
 * 计数用 ConcurrentHashMap，是为异步通知留的余地：工作线程是单线程时用不上，
 * 但一旦换成多线程池，普通 HashMap 会丢更新。
 *
 * 它不修改任何业务数据，只维护自己的计数与输出。
 */
public final class AlertListener implements BusinessEventListener {

    /** 连续失败达到这个次数就告警。 */
    public static final int FAILURE_THRESHOLD = 3;

    /**
     * 默认的敏感权限码。
     *
     * 没有用“包含 admin”这种判断，因为本项目的权限码里没有 admin，
     * ADMIN 是角色名，不是权限码。敏感与否应该由权限定义决定，这里给一组默认值，
     * 构造器允许测试或部署时替换。
     */
    private static final Set<String> DEFAULT_SENSITIVE_CODES = Set.of("system", "perm:assign", "role:assign");

    /** 按用户名记录连续失败次数。 */
    private final Map<String, Integer> failureCounts = new ConcurrentHashMap<>();

    /** 敏感权限码集合。 */
    private final Set<String> sensitiveCodes;

    /** 已发出的告警条数，测试与演示用。 */
    private final AtomicInteger alertCount = new AtomicInteger();

    /** 用默认敏感权限码构造。 */
    public AlertListener() {
        this(DEFAULT_SENSITIVE_CODES);
    }

    /** 指定敏感权限码构造，方便测试。 */
    public AlertListener(Set<String> sensitiveCodes) {
        this.sensitiveCodes = sensitiveCodes == null ? Set.of() : Set.copyOf(sensitiveCodes);
    }

    /** 处理事件。任何异常都只影响这一条告警，不冒到主题。 */
    @Override
    public void onEvent(BusinessEvent event) {
        if (event == null) {
            return;
        }
        try {
            String type = event.getEventType();
            if (EventTypes.LOGIN_FAILURE.equals(type)) {
                handleLoginFailure(event);
            } else if (EventTypes.LOGIN_SUCCESS.equals(type)) {
                failureCounts.remove(userKey(event));
            } else if (EventTypes.PERMISSION_ASSIGN.equals(type)
                    || EventTypes.PERMISSION_REVOKE.equals(type)) {
                handlePermissionChange(event);
            } else if (EventTypes.ROLE_DELETE.equals(type)) {
                alert("删除角色：" + event.getDetails().get("roleName")
                        + "，操作人：" + event.getOperatorName());
            }
        } catch (Exception e) {
            System.err.println("[AlertListener] 告警处理失败：" + e.getMessage());
        }
    }

    /** 连续失败计数，达到阈值就告警。 */
    private void handleLoginFailure(BusinessEvent event) {
        String user = userKey(event);
        int count = failureCounts.merge(user, 1, Integer::sum);
        if (count >= FAILURE_THRESHOLD) {
            alert("连续 " + count + " 次登录失败，用户：" + user
                    + "，原因：" + event.getDetails().get("reason"));
        }
    }

    /** 检查授予与拒绝的权限码里有没有敏感项。 */
    private void handlePermissionChange(BusinessEvent event) {
        String hit = firstSensitive(event.getDetails().get("grantedCodes"));
        if (hit == null) {
            hit = firstSensitive(event.getDetails().get("deniedCodes"));
        }
        if (hit != null) {
            alert("敏感权限变更：" + hit
                    + "，角色：" + event.getDetails().get("roleName")
                    + "，操作人：" + event.getOperatorName());
        }
    }

    /** 在权限码集合里找第一个命中敏感集合的项，没有返回 null。 */
    private String firstSensitive(Object codes) {
        if (!(codes instanceof List<?> list)) {
            return null;
        }
        for (Object code : list) {
            if (code != null && sensitiveCodes.contains(code.toString())) {
                return code.toString();
            }
        }
        return null;
    }

    /** 用户名取事件的操作人名称，缺失时归到 unknown。 */
    private static String userKey(BusinessEvent event) {
        String name = event.getOperatorName();
        return name == null || name.trim().isEmpty() ? "unknown" : name;
    }

    /** 输出一条告警并计数。 */
    private void alert(String message) {
        alertCount.incrementAndGet();
        System.err.println("【告警】" + message);
    }

    /** 已发出的告警条数。 */
    public int getAlertCount() {
        return alertCount.get();
    }

    /** 查某个用户当前的连续失败次数，测试用。 */
    public int failureCount(String username) {
        Integer count = failureCounts.get(username);
        return count == null ? 0 : count;
    }
}
