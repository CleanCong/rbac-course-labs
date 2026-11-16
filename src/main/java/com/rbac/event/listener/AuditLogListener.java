package com.rbac.event.listener;

import com.rbac.dao.AuditLogDao;
import com.rbac.event.BusinessEvent;
import com.rbac.event.support.EventDetails;
import com.rbac.model.AuditLog;
import com.rbac.pattern.observer.BusinessEventListener;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Objects;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * 审计日志监听器：把业务事件落成 audit_log 表的一行。
 *
 * 它只依赖实验一那层定义的 AuditLogDao，不出现任何 JDBC 与具体数据库类，
 * 换族时这个类不用改。
 *
 * 写库失败只记日志，不抛出。审计是业务的旁路：日志少一条可以补，
 * 但绝不能让一次审计失败把已经成功的业务操作变成失败。
 */
public final class AuditLogListener implements BusinessEventListener {

    private static final Logger LOG = Logger.getLogger(AuditLogListener.class.getName());

    /** 审计日志数据访问接口，由装配层按族注入。 */
    private final AuditLogDao auditLogDao;

    /** 注入本族的审计 DAO。 */
    public AuditLogListener(AuditLogDao auditLogDao) {
        this.auditLogDao = Objects.requireNonNull(auditLogDao, "AuditLogDao 不能为空");
    }

    /** 把事件转成审计行并写入。 */
    @Override
    public void onEvent(BusinessEvent event) {
        if (event == null) {
            return;
        }
        try {
            LocalDateTime eventTime = LocalDateTime.ofInstant(
                    Instant.ofEpochMilli(event.getTimestamp()), ZoneId.systemDefault());
            AuditLog log = new AuditLog(event.getEventType(), eventTime,
                    event.getOperatorId(), event.getOperatorName(),
                    EventDetails.encode(event.getDetails()));
            auditLogDao.insert(log);
        } catch (Exception e) {
            LOG.log(Level.WARNING, "审计日志写入失败，事件类型 " + event.getEventType(), e);
        }
    }
}
