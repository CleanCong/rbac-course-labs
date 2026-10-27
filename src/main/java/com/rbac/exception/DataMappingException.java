package com.rbac.exception;

/**
 * 结果集到实体的映射失败：读到应用不认识的状态值、类型对不上、必填列为空。
 *
 * 它和其他异常的语义完全不同：别的异常表示“你的操作被拒绝了”，
 * 这个表示“库里的数据坏了”。前者改输入或改代码就能解决，后者必须人工修数据。
 */
public class DataMappingException extends PersistenceException {

    private static final long serialVersionUID = 1L;

    /** 行映射失败，例如库里出现了枚举不认识的取值。 */
    public DataMappingException(String message) {
        super(message);
    }

    /** 带原因的映射异常，包装 ResultSet 读取时的 SQLException。 */
    public DataMappingException(String message, Throwable cause) {
        super(message, cause);
    }
}
