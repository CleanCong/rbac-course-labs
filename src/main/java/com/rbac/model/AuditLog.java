package com.rbac.model;

import java.time.LocalDateTime;

/**
 * 审计日志实体，对应数据库表 audit_log。
 *
 * 一条记录就是"某个业务事件发生过"的事实：什么类型、什么时候、谁触发的、详情是什么。
 * 它只追加，不修改，也不跟着业务表的删除一起消失。
 *
 * operatorId 存的是操作人主键的快照，不保证这个用户在 users 表里还能查到。
 * 这是有意的：审计要回答的是"当时是谁做的"，不是"现在这个人还在不在"。
 */
public class AuditLog {

    /** 主键，由自增列生成。 */
    private Long id;

    /** 事件类型，如 LOGIN_SUCCESS、PERMISSION_ASSIGN。 */
    private String eventType;

    /** 事件发生时间，精度到秒，由应用层生成。 */
    private LocalDateTime eventTime;

    /** 操作人主键快照，未知时为空。 */
    private Long operatorId;

    /** 操作人名称快照，未知时写 system。 */
    private String operatorName;

    /** 事件详情，k=v 形式，由 EventDetails 编解码。 */
    private String details;

    /** 无参构造器，供 DAO 逐字段填充。 */
    public AuditLog() {
    }

    /** 新建一条待写入的日志：id 由数据库生成，因此不在参数里。 */
    public AuditLog(String eventType, LocalDateTime eventTime, Long operatorId,
                    String operatorName, String details) {
        this.eventType = eventType;
        this.eventTime = eventTime;
        this.operatorId = operatorId;
        this.operatorName = operatorName;
        this.details = details;
    }

    /** 取主键。 */
    public Long getId() {
        return id;
    }

    /** 设置主键，由 DAO 插入后回填。 */
    public void setId(Long id) {
        this.id = id;
    }

    /** 取事件类型。 */
    public String getEventType() {
        return eventType;
    }

    /** 设置事件类型。 */
    public void setEventType(String eventType) {
        this.eventType = eventType;
    }

    /** 取事件发生时间。 */
    public LocalDateTime getEventTime() {
        return eventTime;
    }

    /** 设置事件发生时间。 */
    public void setEventTime(LocalDateTime eventTime) {
        this.eventTime = eventTime;
    }

    /** 取操作人主键，可能为空。 */
    public Long getOperatorId() {
        return operatorId;
    }

    /** 设置操作人主键。 */
    public void setOperatorId(Long operatorId) {
        this.operatorId = operatorId;
    }

    /** 取操作人名称。 */
    public String getOperatorName() {
        return operatorName;
    }

    /** 设置操作人名称。 */
    public void setOperatorName(String operatorName) {
        this.operatorName = operatorName;
    }

    /** 取事件详情文本。 */
    public String getDetails() {
        return details;
    }

    /** 设置事件详情文本。 */
    public void setDetails(String details) {
        this.details = details;
    }

    /** 调试输出，只带关键字段，避免把整段详情打进日志。 */
    @Override
    public String toString() {
        return "AuditLog{" + eventType + ", " + eventTime + ", " + operatorName + "}";
    }
}
