package com.rbac.dao.impl.mysql;

import com.rbac.dao.AuditLogDao;
import com.rbac.dao.impl.Conditions;
import com.rbac.dao.impl.RowMapper;
import com.rbac.model.AuditLog;

import javax.sql.DataSource;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.List;

/**
 * MySQL 族的审计日志 DAO。
 *
 * 只有 INSERT 与 SELECT，没有 UPDATE 与 DELETE。审计表是只追加的，
 * 这一点在 SQL 层面就没有留口子，避免以后有人顺手加一个"清理旧日志"的方法。
 */
public final class MysqlAuditLogDao extends MysqlDaoSupport implements AuditLogDao {

    /** 查询列清单，与行映射保持一致。 */
    private static final String COLUMNS = "id, event_type, event_time, operator_id, operator_name, details";

    /** 新增日志，主键由自增列生成。 */
    private static final String SQL_INSERT = "INSERT INTO audit_log (event_type, event_time, operator_id,"
            + " operator_name, details) VALUES (?, ?, ?, ?, ?)";
    /** 最近若干条，按主键倒序。 */
    private static final String SQL_FIND_RECENT = "SELECT " + COLUMNS + " FROM audit_log"
            + " ORDER BY id DESC LIMIT ?";
    /** 按类型取最近若干条。 */
    private static final String SQL_FIND_BY_TYPE = "SELECT " + COLUMNS + " FROM audit_log"
            + " WHERE event_type = ? ORDER BY id DESC LIMIT ?";
    /** 总条数。 */
    private static final String SQL_FIND_BY_ID = "SELECT " + COLUMNS + " FROM audit_log WHERE id = ?";

    private static final String SQL_COUNT = "SELECT COUNT(*) FROM audit_log";

    private static final RowMapper<AuditLog> MAPPER = MysqlAuditLogDao::mapLog;

    /** 注入本族数据源，与其他 DAO 共用同一个池。 */
    public MysqlAuditLogDao(DataSource dataSource) {
        super(dataSource);
    }

    /** 写入一条日志，时间未给时取当前时间并抹掉毫秒。 */
    @Override
    public long insert(AuditLog log) {
        LocalDateTime eventTime = log.getEventTime() != null
                ? log.getEventTime().withNano(0)
                : LocalDateTime.now().withNano(0);
        log.setEventTime(eventTime);
        long id = executor.insert(SQL_INSERT, log.getEventType(), eventTime,
                log.getOperatorId(), log.getOperatorName(), log.getDetails());
        log.setId(id);
        return id;
    }

    /** 取最近若干条。limit 非法时返回空列表，不抛异常。 */
    @Override
    public List<AuditLog> findRecent(int limit) {
        if (limit <= 0) {
            return List.of();
        }
        return executor.queryList(SQL_FIND_RECENT, MAPPER, limit);
    }

    /** 按事件类型取最近若干条。类型为空时直接返回空列表，避免全表扫描。 */
    @Override
    public List<AuditLog> findByType(String eventType, int limit) {
        if (!Conditions.hasText(eventType) || limit <= 0) {
            return List.of();
        }
        return executor.queryList(SQL_FIND_BY_TYPE, MAPPER, eventType, limit);
    }

    /** 统计总条数，空表返回 0。 */
    @Override
    public AuditLog findById(long id) {
        if (id <= 0) {
            return null;
        }
        return executor.queryOne(SQL_FIND_BY_ID, MAPPER, id);
    }

    @Override
    public long countAll() {
        Long total = executor.queryOne(SQL_COUNT, resultSet -> resultSet.getLong(1));
        return total == null ? 0L : total;
    }

    /** 日志行转实体。operator_id 允许为空，用 wasNull 判断，不依赖驱动对 NULL 的类型转换。 */
    private static AuditLog mapLog(ResultSet resultSet) throws SQLException {
        AuditLog log = new AuditLog();
        log.setId(resultSet.getLong("id"));
        log.setEventType(resultSet.getString("event_type"));
        log.setEventTime(resultSet.getObject("event_time", LocalDateTime.class));
        long rawOperatorId = resultSet.getLong("operator_id");
        log.setOperatorId(resultSet.wasNull() ? null : rawOperatorId);
        log.setOperatorName(resultSet.getString("operator_name"));
        log.setDetails(resultSet.getString("details"));
        return log;
    }
}
