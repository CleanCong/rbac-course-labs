package com.rbac.event;

import java.util.Map;

/**
 * 业务事件接口。
 *
 * 一个事件描述“发生了什么”，而不是“现在是什么”。因此字段都是快照：
 * 发生时间、事件源、操作人、详情，全在事件创建时定下来，监听器不需要再回查业务表。
 *
 * 事件是不可变的：详情在构造后只能通过 addDetail 追加，不能删除或替换，
 * 避免一个监听器改掉内容后影响后面的监听器。
 */
public interface BusinessEvent {

    /** 事件类型，取值见 EventTypes。 */
    String getEventType();

    /** 发生时间，毫秒时间戳。 */
    long getTimestamp();

    /** 事件源，通常是发布事件的那个 Service 实例。 */
    Object getSource();

    /** 操作人主键快照，未知时为 null。 */
    Long getOperatorId();

    /** 操作人名称快照，未知时写 system。 */
    String getOperatorName();

    /** 事件详情，只读。 */
    Map<String, Object> getDetails();
}
