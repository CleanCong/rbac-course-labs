package com.rbac.event;

/**
 * 角色变更事件。
 *
 * 覆盖角色的创建、修改、删除，以及“把角色分配给用户”这四类动作。
 * 删除事件里必须带角色名快照，因为提交之后角色行已经查不到了。
 */
public final class RoleChangeEvent extends AbstractBusinessEvent {

    /** 构造一个角色变更事件。 */
    public RoleChangeEvent(String eventType, Object source, Long operatorId, String operatorName) {
        super(eventType, source, operatorId, operatorName);
    }
}
