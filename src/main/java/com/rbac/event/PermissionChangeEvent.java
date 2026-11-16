package com.rbac.event;

/**
 * 权限变更事件。
 *
 * 对应“某个角色的权限集合变了”这件事。详情里带角色、被授予与被拒绝的权限 id 和权限码，
 * 监听器不需要再查库就能判断这次变更是否敏感。
 */
public final class PermissionChangeEvent extends AbstractBusinessEvent {

    /** 构造一个权限变更事件。 */
    public PermissionChangeEvent(String eventType, Object source, Long operatorId, String operatorName) {
        super(eventType, source, operatorId, operatorName);
    }
}
