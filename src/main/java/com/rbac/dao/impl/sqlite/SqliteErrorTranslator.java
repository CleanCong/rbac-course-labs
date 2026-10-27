package com.rbac.dao.impl.sqlite;

import com.rbac.dao.impl.ErrorMessages;
import com.rbac.dao.impl.SqlErrorTranslator;
import com.rbac.exception.CheckViolationException;
import com.rbac.exception.DuplicateKeyException;
import com.rbac.exception.ForeignKeyViolationException;
import com.rbac.exception.NotNullViolationException;
import com.rbac.exception.PersistenceException;
import com.rbac.exception.SchemaException;

import java.sql.SQLException;

/**
 * SQLite 错误码翻译。
 *
 * 与 MySQL 恰好互补：它给出的消息里带类型说明（UNIQUE / FOREIGN KEY / CHECK / NOT NULL），
 * 但只有"表.列"，拿不到约束名。因此这里按消息片段判定类型、把"表.列"当作约束定位，
 * 上层拿到的仍是与 MySQL 族完全相同的异常类型。
 */
public final class SqliteErrorTranslator implements SqlErrorTranslator {

    private static final String FAMILY = "sqlite";

    private static final int CONSTRAINT_UNIQUE = 2067;
    private static final int CONSTRAINT_PRIMARY_KEY = 1555;
    private static final int CONSTRAINT_FOREIGN_KEY = 787;
    private static final int CONSTRAINT_CHECK = 275;
    private static final int CONSTRAINT_NOT_NULL = 1299;

    /** SQLite 的错误码不可靠，主判断依据是消息里的约束类型片段。 */
    @Override
    public PersistenceException translate(SQLException error, String sql) {
        String message = ErrorMessages.text(error);
        String detail = detail(message);
        int code = error.getErrorCode();

        // 唯一冲突。sqlite-jdbc 的扩展码并不可靠，所以消息判断放在前面，扩展码只作为补充
        if (message.contains("UNIQUE constraint failed") || code == CONSTRAINT_UNIQUE || code == CONSTRAINT_PRIMARY_KEY) {
            return new DuplicateKeyException("唯一约束冲突：" + detail + "（" + FAMILY + "）", detail, error);
        }
        // 外键冲突。连接上没开 PRAGMA 时这一条永远不会触发，正好可以当作开关是否生效的判据
        if (message.contains("FOREIGN KEY constraint failed") || code == CONSTRAINT_FOREIGN_KEY) {
            return new ForeignKeyViolationException("外键约束冲突（" + FAMILY + "），引用的主体不存在"
                    + (detail == null ? "" : "：" + detail), detail, error);
        }
        // CHECK 约束，如 status 越界
        if (message.contains("CHECK constraint failed") || code == CONSTRAINT_CHECK) {
            return new CheckViolationException("取值未通过检查约束：" + detail + "（" + FAMILY + "）", detail, error);
        }
        // 非空约束
        if (message.contains("NOT NULL constraint failed") || code == CONSTRAINT_NOT_NULL) {
            return new NotNullViolationException("非空约束被违反：" + detail + "（" + FAMILY + "）", detail, error);
        }
        // 表或列不存在，说明脚本没执行或结构与代码不一致
        if (message.contains("no such table") || message.contains("no such column")) {
            return new SchemaException("表或列不存在（" + FAMILY + "），请先执行 schema-sqlite.sql：" + sql, error);
        }
        return new PersistenceException("数据访问失败（" + FAMILY + "）：" + message, error);
    }

    /** 取 "failed: " 之后的内容，并去掉驱动加在末尾的右括号。 */
    private static String detail(String message) {
        String raw = ErrorMessages.after(message, "failed: ");
        if (raw == null) {
            return null;
        }
        String trimmed = raw;
        while (trimmed.endsWith(")")) {
            trimmed = trimmed.substring(0, trimmed.length() - 1).trim();
        }
        return trimmed.isEmpty() ? null : trimmed;
    }
}
