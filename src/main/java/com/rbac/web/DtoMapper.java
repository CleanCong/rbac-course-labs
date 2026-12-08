package com.rbac.web;

import com.rbac.dao.PermissionDao;
import com.rbac.dao.RoleDao;
import com.rbac.dao.UserDao;
import com.rbac.model.AuditLog;
import com.rbac.model.Permission;
import com.rbac.model.PermissionGrant;
import com.rbac.model.Role;
import com.rbac.model.User;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 实体到 DTO 的映射。
 *
 * 后端模型是围绕持久化设计的，和界面需要的形状有两处差别：
 * 一是用户没有角色字段，要按 user_roles 另查；
 * 二是角色的授权是按组存的，界面要的是“展开后的有效权限”，这里补上展开与拒绝优先。
 */
public final class DtoMapper {

    private static final DateTimeFormatter TIME_FORMAT =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final UserDao userDao;
    private final RoleDao roleDao;
    private final PermissionDao permissionDao;

    public DtoMapper(UserDao userDao, RoleDao roleDao, PermissionDao permissionDao) {
        this.userDao = userDao;
        this.roleDao = roleDao;
        this.permissionDao = permissionDao;
    }

    public Dtos.UserDto toUser(User user) {
        List<Role> roles = userDao.findRolesByUserId(user.getId());
        List<Long> roleIds = new ArrayList<>();
        List<String> roleNames = new ArrayList<>();
        List<Dtos.RoleRef> roleRefs = new ArrayList<>();
        for (Role role : roles) {
            roleIds.add(role.getId());
            roleNames.add(role.getRoleName());
            roleRefs.add(new Dtos.RoleRef(role.getId(), role.getRoleName(), role.getRoleCode()));
        }
        return new Dtos.UserDto(user.getId(), user.getUsername(), user.getEmail(),
                status(user.getStatus()), roleIds, roleNames, roleRefs, time(user.getCreateTime()));
    }

    public Dtos.RoleDto toRole(Role role, Map<Long, Long> userCounts) {
        List<Long> permissionIds = effectivePermissionIds(role.getId());
        return new Dtos.RoleDto(role.getId(), role.getRoleName(), role.getRoleCode(),
                role.getDescription(), status(role.getStatus()),
                userCounts.getOrDefault(role.getId(), 0L), permissionIds.size(),
                permissionIds, time(role.getCreateTime()));
    }

    /** 角色列表的 userCount 一次算完，避免每个角色都把用户表扫一遍。 */
    public List<Dtos.RoleDto> toRoles(List<Role> roles) {
        Map<Long, Long> counts = new HashMap<>();
        for (User user : userDao.findAll()) {
            for (Role role : userDao.findRolesByUserId(user.getId())) {
                counts.merge(role.getId(), 1L, Long::sum);
            }
        }
        List<Dtos.RoleDto> list = new ArrayList<>();
        for (Role role : roles) {
            list.add(toRole(role, counts));
        }
        return list;
    }

    /** 权限树：从平铺的 permissions 表按 parent_id 组装，字段直接对齐 el-tree。 */
    public List<Dtos.PermissionDto> permissionTree() {
        List<Permission> all = permissionDao.findAll();
        Map<Long, List<Permission>> byParent = new LinkedHashMap<>();
        Set<Long> ids = new LinkedHashSet<>();
        for (Permission permission : all) {
            ids.add(permission.getId());
        }
        List<Permission> roots = new ArrayList<>();
        for (Permission permission : all) {
            Long parentId = permission.getParentId();
            if (parentId == null || !ids.contains(parentId)) {
                roots.add(permission);
            } else {
                byParent.computeIfAbsent(parentId, key -> new ArrayList<>()).add(permission);
            }
        }
        List<Dtos.PermissionDto> tree = new ArrayList<>();
        for (Permission root : roots) {
            tree.add(toPermission(root, byParent));
        }
        return tree;
    }

    private Dtos.PermissionDto toPermission(Permission permission,
                                            Map<Long, List<Permission>> byParent) {
        List<Dtos.PermissionDto> children = new ArrayList<>();
        for (Permission child : byParent.getOrDefault(permission.getId(), List.of())) {
            children.add(toPermission(child, byParent));
        }
        return new Dtos.PermissionDto(permission.getId(), permission.getParentId(),
                permission.getPermCode(), permission.getPermName(), permission.getResource(),
                permission.getAction(), children);
    }

    public Dtos.AuditDto toAudit(AuditLog log) {
        return new Dtos.AuditDto(log.getId(), log.getEventType(), time(log.getEventTime()),
                log.getOperatorId(), log.getOperatorName(), log.getDetails(), auditResult(log));
    }

    public List<Dtos.AuditDto> toAudits(List<AuditLog> logs) {
        List<Dtos.AuditDto> list = new ArrayList<>();
        for (AuditLog log : logs) {
            list.add(toAudit(log));
        }
        return list;
    }

    /**
     * 结果推导。审计表没有 result 列：安全事件把结果写在 details 的 result= 里，
     * 业务事件用 *_FAILURE 这类事件类型表达。
     */
    public static String auditResult(AuditLog log) {
        String details = log.getDetails() == null ? "" : log.getDetails();
        if (details.contains("result=ALLOWED")) {
            return "SUCCESS";
        }
        if (details.contains("result=DENIED")
                || details.contains("result=UNAUTHENTICATED")
                || details.contains("result=CHECK_FAILED")) {
            return "FAILED";
        }
        String type = log.getEventType() == null ? "" : log.getEventType();
        return type.contains("FAILURE") || type.endsWith("_FAIL") ? "FAILED" : "SUCCESS";
    }

    /**
     * 角色的有效权限：直接授予的组向下展开，直接拒绝的组同样向下展开，最后做差集。
     * 展开时尊重 override_parent：标了这一位的节点不会被父级带下来，除非它被直接授予。
     */
    private List<Long> effectivePermissionIds(Long roleId) {
        List<Permission> all = permissionDao.findAll();
        Map<Long, List<Permission>> children = new HashMap<>();
        for (Permission permission : all) {
            if (permission.getParentId() != null) {
                children.computeIfAbsent(permission.getParentId(), key -> new ArrayList<>())
                        .add(permission);
            }
        }

        Set<Long> granted = new LinkedHashSet<>();
        Set<Long> denied = new LinkedHashSet<>();
        for (PermissionGrant grant : roleDao.findGrantsByRoleId(roleId)) {
            if (grant.isDenied()) {
                denied.add(grant.getPermission().getId());
            } else {
                granted.add(grant.getPermission().getId());
            }
        }

        Set<Long> effective = new LinkedHashSet<>(granted);
        for (Long id : granted) {
            expand(id, children, granted, effective);
        }
        Set<Long> deniedAll = new LinkedHashSet<>(denied);
        for (Long id : denied) {
            expand(id, children, denied, deniedAll);
        }
        effective.removeAll(deniedAll);
        return new ArrayList<>(effective);
    }

    private void expand(Long rootId, Map<Long, List<Permission>> children,
                        Set<Long> directIds, Set<Long> target) {
        Deque<Long> stack = new ArrayDeque<>();
        stack.push(rootId);
        while (!stack.isEmpty()) {
            Long parentId = stack.pop();
            for (Permission child : children.getOrDefault(parentId, List.of())) {
                if (child.isOverrideParent() && !directIds.contains(child.getId())) {
                    continue;
                }
                if (target.add(child.getId())) {
                    stack.push(child.getId());
                }
            }
        }
    }

    private static String status(Enum<?> status) {
        return status == null ? null : status.name();
    }

    private static String time(LocalDateTime time) {
        return time == null ? null : TIME_FORMAT.format(time);
    }
}
