package com.rbac.event;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 业务事件的公共实现。
 *
 * 三个具体事件除了类名没有别的差别，字段与取值逻辑都在这里，避免抄三遍。
 * 用 LinkedHashMap 保存详情，输出顺序与添加顺序一致，审计文本读起来稳定，
 * 两族比对时也不会因为 Map 的遍历顺序不同而误报。
 */
public abstract class AbstractBusinessEvent implements BusinessEvent {

    /** 事件类型。 */
    private final String eventType;

    /** 发生时间，构造时定下，之后不再变化。 */
    private final long timestamp;

    /** 事件源。 */
    private final Object source;

    /** 操作人主键快照。 */
    private final Long operatorId;

    /** 操作人名称快照。 */
    private final String operatorName;

    /** 事件详情，按添加顺序保存。 */
    private final Map<String, Object> details = new LinkedHashMap<>();

    /** 子类构造时传入公共字段。 */
    protected AbstractBusinessEvent(String eventType, Object source, Long operatorId, String operatorName) {
        if (eventType == null || eventType.trim().isEmpty()) {
            throw new IllegalArgumentException("事件类型不能为空");
        }
        this.eventType = eventType;
        this.timestamp = System.currentTimeMillis();
        this.source = source;
        this.operatorId = operatorId;
        this.operatorName = operatorName == null || operatorName.trim().isEmpty()
                ? "system"
                : operatorName;
    }

    /** 追加一条详情。key 为空时忽略，避免写出没有名字的字段。 */
    public void addDetail(String key, Object value) {
        if (key != null && !key.trim().isEmpty()) {
            details.put(key, value);
        }
    }

    /** 取事件类型。 */
    @Override
    public String getEventType() {
        return eventType;
    }

    /** 取发生时间的毫秒值。 */
    @Override
    public long getTimestamp() {
        return timestamp;
    }

    /** 取事件源。 */
    @Override
    public Object getSource() {
        return source;
    }

    /** 取操作人主键。 */
    @Override
    public Long getOperatorId() {
        return operatorId;
    }

    /** 取操作人名称。 */
    @Override
    public String getOperatorName() {
        return operatorName;
    }

    /** 取只读的详情视图，防止监听器改动影响后面的监听器。 */
    @Override
    public Map<String, Object> getDetails() {
        return Collections.unmodifiableMap(details);
    }

    /** 调试输出，只带类型与操作人。 */
    @Override
    public String toString() {
        return eventType + "(" + operatorName + ")";
    }
}
