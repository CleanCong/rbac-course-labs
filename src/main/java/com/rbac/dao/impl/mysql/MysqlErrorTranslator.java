package com.rbac.dao.impl.mysql;

import com.rbac.dao.impl.ErrorMessages;
import com.rbac.dao.impl.SqlErrorTranslator;
import com.rbac.exception.CheckViolationException;
import com.rbac.exception.ConnectionException;
import com.rbac.exception.DuplicateKeyException;
import com.rbac.exception.ForeignKeyViolationException;
import com.rbac.exception.NotNullViolationException;
import com.rbac.exception.PersistenceException;
import com.rbac.exception.SchemaException;

import java.sql.SQLException;

/** MySQL 错误码翻译。只有这里认识 1062、1452 这些数字，上层永远看不到。 */
public final class MysqlErrorTranslator implements SqlErrorTranslator {

    private static final String FAMILY = "mysql";

    private static final int DUPLICATE_ENTRY = 1062;
    private static final int CHILD_ROW_VIOLATION = 1452;
    private static final int PARENT_ROW_VIOLATION = 1451;
    private static final int COLUMN_CANNOT_BE_NULL = 1048;
    private static final int CHECK_CONSTRAINT_VIOLATED = 3819;
    private static final int TABLE_NOT_EXIST = 1146;
    private static final int ACCESS_DENIED = 1045;
    private static final int UNKNOWN_DATABASE = 1049;
    private static final int CANNOT_CONNECT = 2003;
    private static final int CONNECTION_LOST = 2013;

    /** 把驱动的数字错误码翻成本项目的异常类型，SQL 一并带上便于定位。 */
    @Override
    public PersistenceException translate(SQLException error, String sql) {
        String message = ErrorMessages.text(error);
        String constraint = constraintName(message);
        int code = error.getErrorCode();

        switch (code) {
            // 唯一约束冲突，消息里带着 表名.约束名
            case DUPLICATE_ENTRY:
                return new DuplicateKeyException("唯一约束冲突：" + constraint
                        + "（" + FAMILY + "）", constraint, error);
            // 插入子行时引用的主体不存在
            case CHILD_ROW_VIOLATION:
            // 删除父行时仍被引用；本级联删除之后基本不会出现
            case PARENT_ROW_VIOLATION:
                return new ForeignKeyViolationException("外键约束冲突：" + constraint
                        + "（" + FAMILY + "），引用的主体不存在或仍被引用", constraint, error);
            // CHECK 约束，如 status 越界、email 为空串
            case CHECK_CONSTRAINT_VIOLATED:
                return new CheckViolationException("取值未通过检查约束：" + constraint
                        + "（" + FAMILY + "）", constraint, error);
            // 非空约束，属于程序缺陷而不是输入问题
            case COLUMN_CANNOT_BE_NULL:
                return new NotNullViolationException("非空约束被违反：" + constraint
                        + "（" + FAMILY + "）", constraint, error);
            // 表没建，通常是初始化脚本没跑
            case TABLE_NOT_EXIST:
                return new SchemaException("表不存在（" + FAMILY + "），请先执行 schema-mysql.sql：" + sql, error);
            // 账号或密码不对
            case ACCESS_DENIED:
            // 库不存在
            case UNKNOWN_DATABASE:
            // 服务没起、端口不通
            case CANNOT_CONNECT:
            // 连接中途断开
            case CONNECTION_LOST:
                return new ConnectionException("连接或认证失败（" + FAMILY + "）：" + message, error);
            default:
                break;
        }
        if (error.getSQLState() != null && error.getSQLState().startsWith("08")) {
            return new ConnectionException("连接异常（" + FAMILY + "）：" + message, error);
        }
        return new PersistenceException("数据访问失败（" + FAMILY + "）：" + message, error);
    }

    /** MySQL 8 的唯一冲突消息形如 Duplicate entry 'admin' for key 'users.uk_users_username'。 */
    private String constraintName(String message) {
        String raw = ErrorMessages.between(message, "for key '", "'");
        if (raw == null) {
            raw = ErrorMessages.between(message, "constraint '", "'");
        }
        if (raw == null) {
            raw = ErrorMessages.between(message, "Column '", "'");
        }
        return ErrorMessages.lastSegment(raw, '.');
    }
}
