package com.rbac.web;

import java.util.List;

/**
 * Web 层的传输对象。
 *
 * 只放接口需要暴露的字段：实体里的 passwordHash / plainPassword 一律不出现在这里。
 * 用 record 是为了让“契约字段”在编译期固定下来，改字段时所有构造点都会报错。
 */
public final class Dtos {

    private Dtos() {
    }

    /** 统一响应包装。 */
    public record ApiResponse(boolean success, Object data, String message) {
    }

    /** 分页结果。 */
    public record PageResult(List<?> list, long total, int page, int size) {
    }

    /** 登录结果：token + 用户 + 权限码。 */
    public record LoginResult(String token, UserDto user, List<String> permissions) {
    }

    /** 当前用户资料。 */
    public record ProfileResult(UserDto user, List<String> permissions) {
    }

    /** 用户。不含任何口令字段。 */
    public record UserDto(Long id, String username, String email, String status,
                          List<Long> roleIds, List<String> roleNames, List<RoleRef> roles,
                          String createTime) {
    }

    /** 用户身上的角色摘要。 */
    public record RoleRef(Long id, String roleName, String roleCode) {
    }

    /** 角色。permissionIds 是展开后的有效权限 id，供权限树回显。 */
    public record RoleDto(Long id, String roleName, String roleCode, String description,
                          String status, long userCount, int permissionCount,
                          List<Long> permissionIds, String createTime) {
    }

    /** 权限树节点，字段对齐前端 el-tree（node-key=id / label=permName / children）。 */
    public record PermissionDto(Long id, Long parentId, String permCode, String permName,
                                String resource, String action, List<PermissionDto> children) {
    }

    /** 审计日志。后端只有六列，result 由事件类型与 details 推导，供界面筛选。 */
    public record AuditDto(Long id, String eventType, String eventTime, Long operatorId,
                           String operatorName, String details, String result) {
    }
}
