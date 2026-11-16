package com.rbac.event;

/**
 * 用户登录事件。
 *
 * 成功和失败共用一个类，用 eventType 区分：登录失败也是一种发生过的业务事实，
 * 审计需要它，告警也需要它。失败时详情里带 reason，说明失败在哪一步。
 */
public final class UserLoginEvent extends AbstractBusinessEvent {

    /** 构造一个登录事件。eventType 取 EventTypes 里的 LOGIN_SUCCESS 或 LOGIN_FAILURE。 */
    public UserLoginEvent(String eventType, Object source, Long operatorId, String operatorName) {
        super(eventType, source, operatorId, operatorName);
    }
}
