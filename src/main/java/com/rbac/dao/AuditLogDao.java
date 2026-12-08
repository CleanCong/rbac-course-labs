package com.rbac.dao;

import com.rbac.model.AuditLog;

import java.util.List;

/**
 * 审计日志数据访问接口。
 *
 * 只有写和查，没有改和删：审计记录一旦落库就是事实，不提供修改入口。
 * 这也是它和另外三个 DAO 最大的区别——业务数据可以改，审计不行。
 *
 * 查询一律按主键倒序，最新的排在最前面，与审计页面的展示顺序一致。
 * limit 由调用方给，DAO 只负责在参数非法时返回空列表，不替上层决定默认值。
 */
public interface AuditLogDao {

    /** 写入一条日志，返回生成的主键。 */
    long insert(AuditLog log);

    /** 取最近若干条，按主键倒序。limit 小于等于 0 时返回空列表。 */
    List<AuditLog> findRecent(int limit);

    /** 按事件类型取最近若干条，按主键倒序。 */
    List<AuditLog> findByType(String eventType, int limit);

    /** 按主键查一条，不存在返回 null。 */
    AuditLog findById(long id);

    /** 统计总条数，用于演示与校验。 */
    long countAll();
}
