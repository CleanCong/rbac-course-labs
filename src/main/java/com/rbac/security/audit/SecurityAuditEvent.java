package com.rbac.security.audit;

import com.rbac.event.AbstractBusinessEvent;
import com.rbac.event.EventTypes;

/**
 * 安全审计事件。
 *
 * 复用实验四的事件体系：类型统一为 SECURITY_AUDIT，具体结果放在 details.result，
 * 这样实验四的 AuditLogListener 不需要改一行就能落库。
 *
 * 未登录访问时 operatorId 为 null，operatorName 显式写 anonymous，
 * 不能让它落到 AbstractBusinessEvent 的默认值 system——匿名访问不是系统操作。
 */
public final class SecurityAuditEvent extends AbstractBusinessEvent {

    /** 校验通过。 */
    public static final String RESULT_ALLOWED = "ALLOWED";
    /** 已登录但权限不足。 */
    public static final String RESULT_DENIED = "DENIED";
    /** 未登录或身份缺失。 */
    public static final String RESULT_UNAUTHENTICATED = "UNAUTHENTICATED";
    /**
     * 安全检查本身失败：身份查询或权限查询抛了异常。
     *
     * 这不是一次正常的拒绝，不能记成 DENIED，否则审计里分不清“这个人没有权限”
     * 和“权限服务坏了”。处理上仍然是 fail-closed，调用被阻断。
     */
    public static final String RESULT_CHECK_FAILED = "CHECK_FAILED";

    /** 构造一条安全审计事件。 */
    public SecurityAuditEvent(Object source, Long operatorId, String operatorName,
                              String endpoint, String requiredPermission,
                              String result, String detail) {
        super(EventTypes.SECURITY_AUDIT, source, operatorId,
                operatorName == null || operatorName.trim().isEmpty() ? "anonymous" : operatorName);
        addDetail("endpoint", endpoint);
        addDetail("requiredPermission", requiredPermission == null ? "" : requiredPermission);
        addDetail("result", result);
        addDetail("detail", detail == null ? "" : detail);
    }
}
