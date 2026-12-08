package com.rbac.service.impl;

import com.rbac.dao.RoleDao;
import com.rbac.event.EventTypes;
import com.rbac.event.PermissionChangeEvent;
import com.rbac.event.RoleChangeEvent;
import com.rbac.exception.DuplicateKeyException;
import com.rbac.exception.ForeignKeyViolationException;
import com.rbac.model.Permission;
import com.rbac.model.Role;
import com.rbac.model.RoleStatus;
import com.rbac.pattern.observer.EventSubject;
import com.rbac.service.PermissionService;
import com.rbac.service.RoleService;
import com.rbac.service.exception.BusinessException;
import com.rbac.service.exception.PermissionDeniedException;
import com.rbac.service.exception.RoleNotFoundException;
import com.rbac.service.support.Operator;
import com.rbac.service.support.OperatorContext;
import com.rbac.service.support.PermissionCache;
import com.rbac.service.support.Validators;
import com.rbac.tx.TransactionTemplate;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * 角色业务实现。
 *
 * 依赖三个东西：角色 DAO 负责落库，权限服务用来确认“要分配的权限确实存在”，
 * 事务模板负责把“先清空、再写入”包成一个整体。
 *
 * 依赖的是 PermissionService 接口而不是 PermissionDao：需要的是“系统里有哪些权限”这个业务事实，
 * 至于它是一次查询算出来的还是从缓存里拿的，角色服务不关心。
 */
public final class RoleServiceImpl implements RoleService {

    /** 角色数据访问接口。 */
    private final RoleDao roleDao;

    /** 权限服务，只在分配业务里用来校验权限 id 是否合法。 */
    private final PermissionService permissionService;

    /** 事务模板，分配业务必须整体成功或整体失败。 */
    private final TransactionTemplate transactionTemplate;

    /** 事件主题，角色与权限变更之后在这里发布事件。 */
    private final EventSubject eventSubject;

    /** 构造注入。五个依赖全部是接口或工具，没有一个具体实现类，换数据库不需要改这里。 */
    public RoleServiceImpl(RoleDao roleDao, PermissionService permissionService,
                           TransactionTemplate transactionTemplate, EventSubject eventSubject) {
        this.roleDao = roleDao;
        this.permissionService = permissionService;
        this.transactionTemplate = transactionTemplate;
        this.eventSubject = Objects.requireNonNull(eventSubject, "事件主题不能为空");
    }

    /**
     * 新建角色。
     *
     * 重名检查先查一次是为了给出清楚的提示，但先查后插本身挡不住并发，
     * 所以插入处还要捕获唯一约束异常再做一次翻译——两道都要有，少一道就会漏。
     */
    @Override
    public Role createRole(Role role) {
        if (role == null) {
            throw new BusinessException("角色信息不能为空");
        }
        String name = Validators.requireText(role.getRoleName(), "角色名");
        Validators.requireMaxLength(name, 50, "角色名");
        Validators.requireMaxLength(role.getDescription(), 200, "角色说明");
        if (roleDao.findByRoleName(name) != null) {
            throw new BusinessException("角色名已存在：" + name);
        }

        String code = role.getRoleCode();
        if (code == null || code.trim().isEmpty()) {
            code = name;
        }
        code = code.trim();
        Validators.requireMaxLength(code, 50, "角色标识");
        role.setRoleName(name);
        role.setRoleCode(code);
        if (role.getStatus() == null) {
            role.setStatus(RoleStatus.ENABLED);
        }
        if (role.getCreateTime() == null) {
            role.setCreateTime(LocalDateTime.now().withNano(0));
        }
        try {
            roleDao.insert(role);
        } catch (DuplicateKeyException e) {
            throw new BusinessException("角色名或角色标识已存在：" + name, e);
        }
        publishRole(EventTypes.ROLE_CREATE, role);
        return role;
    }

    /** 修改角色。状态没传时沿用库里的值，避免一次改名把禁用角色意外改回启用。 */
    @Override
    public Role updateRole(Role role) {
        if (role == null) {
            throw new BusinessException("角色信息不能为空");
        }
        long id = Validators.requireId(role.getId(), "角色主键");
        Role existing = roleDao.findById(id);
        if (existing == null) {
            throw new RoleNotFoundException("角色不存在：" + id);
        }
        String name = Validators.requireText(role.getRoleName(), "角色名");
        Validators.requireMaxLength(name, 50, "角色名");
        Validators.requireMaxLength(role.getDescription(), 200, "角色说明");

        String code = role.getRoleCode();
        if (code == null || code.trim().isEmpty()) {
            code = existing.getRoleCode() != null ? existing.getRoleCode() : name;
        }
        code = code.trim();
        Validators.requireMaxLength(code, 50, "角色标识");
        role.setRoleCode(code);

        Role sameName = roleDao.findByRoleName(name);
        if (sameName != null && !sameName.getId().equals(id)) {
            throw new BusinessException("角色名已被占用：" + name);
        }

        role.setRoleName(name);
        if (role.getStatus() == null) {
            role.setStatus(existing.getStatus());
        }
        role.setCreateTime(existing.getCreateTime());
        try {
            roleDao.update(role);
        } catch (DuplicateKeyException e) {
            throw new BusinessException("角色名或角色标识已被占用：" + name, e);
        }
        publishRole(EventTypes.ROLE_UPDATE, role);
        return role;
    }

    /** 删除角色。授权与用户绑定由外键级联删除，这里只删主表一行。 */
    @Override
    public void deleteRole(Long roleId) {
        long id = Validators.requireId(roleId, "角色主键");
        Role role = roleDao.findById(id);
        if (role == null) {
            throw new RoleNotFoundException("角色不存在：" + id);
        }
        roleDao.deleteById(id);
        // 角色没了，它身上的授权和用户绑定都随外键级联消失，用户算出来的权限会变
        PermissionCache.invalidate();
        // 删完就查不到 role 了，事件里的角色名必须是删除前取好的快照
        publishRole(EventTypes.ROLE_DELETE, role);
    }

    /** 按主键查，找不到抛 RoleNotFoundException。 */
    @Override
    public Role findById(Long roleId) {
        long id = Validators.requireId(roleId, "角色主键");
        Role role = roleDao.findById(id);
        if (role == null) {
            throw new RoleNotFoundException("角色不存在：" + id);
        }
        return role;
    }

    /** 按角色名查，找不到返回 null，供“这个名字可用吗”这类判断使用。 */
    @Override
    public Role findByRoleName(String roleName) {
        String name = Validators.requireText(roleName, "角色名");
        return roleDao.findByRoleName(name);
    }

    /** 查询全部角色。数据量小，不提供分页版本，界面上的下拉框直接用这个。 */
    @Override
    public List<Role> findAll() {
        return roleDao.findAll();
    }

    /** 按关键字分页，页码从 1 开始换算成 offset。 */
    @Override
    public List<Role> findRolesByCondition(String keyword, int page, int size) {
        Validators.requirePage(page, size);
        return roleDao.findByCondition(keyword, (page - 1) * size, size);
    }

    /** 统计总数，供上层算总页数。 */
    @Override
    public long countRolesByCondition(String keyword) {
        return roleDao.countByCondition(keyword);
    }

    /** 禁用角色。已经是禁用状态就直接返回，重复操作不报错。 */
    @Override
    public void disableRole(Long roleId) {
        changeStatus(roleId, RoleStatus.DISABLED);
    }

    /** 启用角色。 */
    @Override
    public void enableRole(Long roleId) {
        changeStatus(roleId, RoleStatus.ENABLED);
    }

    /**
     * 重新分配角色的权限。
     *
     * 三个步骤：确认角色存在、确认每个权限 id 都真实存在、在一个事务里先清后插。
     *
     * 权限合法性用一次 findAll 建集合来判断，而不是逐个 findById：
     * 分配十条权限就是十次查询，而一次全量查询本来就要读的权限表只有几十行。
     */
    @Override
    public void assignPermissionsToRole(Long roleId, List<Long> permissionIds) {
        assignPermissionsToRole(roleId, permissionIds, List.of());
    }

    /**
     * 带拒绝的整体替换。
     *
     * 三个列表的语义不同：granted 是要给它的，denied 是明确不给的，
     * 两个都没出现的表示没表过态，由继承决定。校验阶段先把"权限不存在"和
     * "同一权限既给又禁"挡掉，再进事务，避免写了一半才发现参数有问题。
     */
    @Override
    public void assignPermissionsToRole(Long roleId, List<Long> grantedIds, List<Long> deniedIds) {
        long id = Validators.requireId(roleId, "角色主键");
        Role role = roleDao.findById(id);
        if (role == null) {
            throw new RoleNotFoundException("角色不存在：" + id);
        }

        List<Long> granted = grantedIds == null ? List.of() : grantedIds;
        List<Long> denied = deniedIds == null ? List.of() : deniedIds;
        // 一次全量查询同时做两件事：校验 id 是否存在，以及把 id 翻译成权限码。
        // 事件里带权限码而不是只带 id，告警监听器就不用再回查权限表。
        Map<Long, String> knownCodes = new HashMap<>();
        for (Permission permission : permissionService.findAll()) {
            knownCodes.put(permission.getId(), permission.getPermCode());
        }

        Set<Long> seen = new HashSet<>();
        for (Long permissionId : granted) {
            long pid = Validators.requireId(permissionId, "权限主键");
            if (!knownCodes.containsKey(pid)) {
                throw new PermissionDeniedException("权限不存在，无法分配：" + pid);
            }
            seen.add(pid);
        }
        for (Long permissionId : denied) {
            long pid = Validators.requireId(permissionId, "权限主键");
            if (!knownCodes.containsKey(pid)) {
                throw new PermissionDeniedException("权限不存在，无法拒绝：" + pid);
            }
            if (!seen.add(pid)) {
                throw new BusinessException("同一条权限不能既授予又拒绝：" + pid);
            }
        }

        // 清空与写入必须在一起：拆成两次调用的话，清空成功而写入失败，这个角色的权限就没了
        transactionTemplate.run(() -> {
            roleDao.deletePermissionsByRoleId(id);
            for (Long permissionId : granted) {
                try {
                    roleDao.assignPermission(id, permissionId);
                } catch (ForeignKeyViolationException e) {
                    // 权限在校验之后、插入之前被删掉了。外键异常直接抛到界面上没人看得懂，
                    // 翻译成业务异常，并让事务整体回滚到清空之前。
                    throw new PermissionDeniedException("权限已被删除，无法分配：" + permissionId);
                }
            }
            for (Long permissionId : denied) {
                try {
                    roleDao.assignPermission(id, permissionId, true);
                } catch (ForeignKeyViolationException e) {
                    throw new PermissionDeniedException("权限已被删除，无法拒绝：" + permissionId);
                }
            }
        });
        // 授权变了，所有算过这个角色相关权限的缓存都要作废
        PermissionCache.invalidate();
        publishPermissionChange(role, granted, denied, knownCodes);
    }

    /** 查角色拥有的权限，角色不存在时抛异常而不是返回空列表，避免把“查无此角色”误当成“没有任何权限”。 */
    @Override
    public List<Permission> getRolePermissions(Long roleId) {
        long id = Validators.requireId(roleId, "角色主键");
        if (roleDao.findById(id) == null) {
            throw new RoleNotFoundException("角色不存在：" + id);
        }
        return roleDao.findPermissionsByRoleId(id);
    }

    /** 状态变更的共用实现。先查再改，顺带处理幂等。 */
    private void changeStatus(Long roleId, RoleStatus target) {
        long id = Validators.requireId(roleId, "角色主键");
        Role role = roleDao.findById(id);
        if (role == null) {
            throw new RoleNotFoundException("角色不存在：" + id);
        }
        if (role.getStatus() == target) {
            return;
        }
        roleDao.updateStatus(id, target.getCode());
        role.setStatus(target);
        // 禁用的角色不再贡献权限，这也是会改变用户权限集合的写操作
        PermissionCache.invalidate();
        publishRole(EventTypes.ROLE_UPDATE, role, "status", target.name());
    }

    /** 发布角色事件，操作人从上下文取，没设置时按 system 处理。 */
    private void publishRole(String type, Role role) {
        publishRole(type, role, null, null);
    }

    /** 发布角色事件，可附带一个额外字段，比如状态变更的 status。 */
    private void publishRole(String type, Role role, String extraKey, Object extraValue) {
        Operator operator = OperatorContext.currentOrSystem();
        RoleChangeEvent event = new RoleChangeEvent(type, this, operator.getId(), operator.getName());
        event.addDetail("roleId", role.getId());
        event.addDetail("roleName", role.getRoleName());
        if (extraKey != null) {
            event.addDetail(extraKey, extraValue);
        }
        eventSubject.notifyListeners(event);
    }

    /** 发布权限变更事件，带上 id 与权限码，告警监听器不需要回查权限表。 */
    private void publishPermissionChange(Role role, List<Long> granted, List<Long> denied,
                                         Map<Long, String> knownCodes) {
        Operator operator = OperatorContext.currentOrSystem();
        PermissionChangeEvent event = new PermissionChangeEvent(
                granted.isEmpty() ? EventTypes.PERMISSION_REVOKE : EventTypes.PERMISSION_ASSIGN,
                this, operator.getId(), operator.getName());
        event.addDetail("roleId", role.getId());
        event.addDetail("roleName", role.getRoleName());
        event.addDetail("grantedIds", granted);
        event.addDetail("deniedIds", denied);
        event.addDetail("grantedCodes", codesOf(granted, knownCodes));
        event.addDetail("deniedCodes", codesOf(denied, knownCodes));
        event.addDetail("grantedCount", granted.size());
        event.addDetail("deniedCount", denied.size());
        eventSubject.notifyListeners(event);
    }

    /** 把权限 id 翻译成权限码，顺序与传入的 id 一致。 */
    private static List<String> codesOf(List<Long> ids, Map<Long, String> knownCodes) {
        List<String> codes = new ArrayList<>(ids.size());
        for (Long id : ids) {
            String code = knownCodes.get(id);
            if (code != null) {
                codes.add(code);
            }
        }
        return codes;
    }
}
