package com.rbac.service.impl;

import com.rbac.dao.PermissionDao;
import com.rbac.exception.DuplicateKeyException;
import com.rbac.model.Permission;
import com.rbac.pattern.composite.PermissionComponent;
import com.rbac.pattern.composite.PermissionGroup;
import com.rbac.pattern.composite.SinglePermission;
import com.rbac.service.PermissionService;
import com.rbac.service.exception.BusinessException;
import com.rbac.service.support.Validators;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 权限业务实现。
 *
 * 依赖只有 PermissionDao 一个，看起来最简单，但它要负责权限树这件事，
 * 所以 buildPermissionTree 的注释写得比别处细一些。
 *
 * 没有引入事务：这里的方法都是单表操作，一条 SQL 本身就是原子的，
 * 加事务只会多一次提交开销，不会带来额外的正确性。
 */
public final class PermissionServiceImpl implements PermissionService {

    /** 权限数据访问接口，由构造器注入。 */
    private final PermissionDao permissionDao;

    /** 注入 DAO 接口而不是工厂：工厂能造的另外两个 DAO 这个类用不到，拿到手只会让人误以为它们有关。 */
    public PermissionServiceImpl(PermissionDao permissionDao) {
        this.permissionDao = permissionDao;
    }

    /**
     * 新建权限。
     *
     * 除了常规的必填与长度校验，这里还有一条项目特有的规则：权限码必须等于 resource + ":" + action。
     * 三者本来描述的是同一件事的两个维度，如果允许它们不对应，库里的数据就会出现
     * “码叫 user:add、维度是 role/read”这种自相矛盾的行，而权限判定只认权限码，
     * 界面上按资源筛选时又会按维度查，结果是两处看到的东西对不上。
     */
    @Override
    public Permission createPermission(Permission permission) {
        if (permission == null) {
            throw new BusinessException("权限信息不能为空");
        }
        String code = Validators.requireText(permission.getPermCode(), "权限码");
        String name = Validators.requireText(permission.getPermName(), "权限名称");
        String resource = Validators.requireText(permission.getResource(), "资源类型");
        String action = Validators.requireText(permission.getAction(), "动作");
        Validators.requireMaxLength(code, 50, "权限码");
        Validators.requireMaxLength(name, 50, "权限名称");

        String expected = resource + ":" + action;
        if (!expected.equals(code)) {
            throw new BusinessException("权限码与资源、动作不一致：应为 " + expected + "，实际为 " + code);
        }
        if (permissionDao.findByPermCode(code) != null) {
            throw new BusinessException("权限码已存在：" + code);
        }

        permission.setPermCode(code);
        permission.setPermName(name);
        permission.setResource(resource);
        permission.setAction(action);
        if (permission.getCreateTime() == null) {
            permission.setCreateTime(LocalDateTime.now().withNano(0));
        }
        try {
            permissionDao.insert(permission);
        } catch (DuplicateKeyException e) {
            // 并发下另一个请求刚插进同一个码，先查后插挡不住，这里兜住唯一约束
            throw new BusinessException("权限码已存在：" + code, e);
        }
        return permission;
    }

    /** 只改显示名称。权限码与维度一旦生成就固定，改了会让代码里引用的标识与数据对不上。 */
    @Override
    public Permission updatePermission(Permission permission) {
        if (permission == null) {
            throw new BusinessException("权限信息不能为空");
        }
        long id = Validators.requireId(permission.getId(), "权限主键");
        if (permissionDao.findById(id) == null) {
            throw new BusinessException("权限不存在：" + id);
        }
        String name = Validators.requireText(permission.getPermName(), "权限名称");
        Validators.requireMaxLength(name, 50, "权限名称");
        permission.setPermName(name);
        permissionDao.update(permission);
        return permissionDao.findById(id);
    }

    /** 删除权限。已分配给角色的关联记录由外键级联删除。 */
    @Override
    public void deletePermission(Long permissionId) {
        long id = Validators.requireId(permissionId, "权限主键");
        if (permissionDao.findById(id) == null) {
            throw new BusinessException("权限不存在：" + id);
        }
        permissionDao.deleteById(id);
    }

    /** 按主键查，找不到按业务异常处理，与用户、角色两个服务的口径一致。 */
    @Override
    public Permission findById(Long permissionId) {
        long id = Validators.requireId(permissionId, "权限主键");
        Permission permission = permissionDao.findById(id);
        if (permission == null) {
            throw new BusinessException("权限不存在：" + id);
        }
        return permission;
    }

    /** 按权限码查，找不到返回 null。 */
    @Override
    public Permission findByPermCode(String permCode) {
        String code = Validators.requireText(permCode, "权限码");
        return permissionDao.findByPermCode(code);
    }

    /** 查询全部权限，按主键升序。 */
    @Override
    public List<Permission> findAll() {
        return permissionDao.findAll();
    }

    /**
     * 构建权限树。
     *
     * 数据源是 permissionDao.findAll()，父子关系由 resource 列推导：
     * 每条权限挂到同名的资源组下面，资源组统一挂在 root 下，最终是两层结构。
     *
     * 用 LinkedHashMap 收集分组，是为了让树里的资源顺序与库里读出来的顺序一致；
     * 换成 HashMap 的话每次运行的展示顺序都可能不同，两族比对时会出现“数据一样但输出不一样”的假失败。
     */
    @Override
    public PermissionComponent buildPermissionTree() {
        PermissionGroup root = new PermissionGroup("root", "系统权限根节点");
        Map<String, PermissionGroup> groups = new LinkedHashMap<>();
        for (Permission permission : permissionDao.findAll()) {
            String resource = permission.getResource();
            PermissionGroup group = groups.get(resource);
            if (group == null) {
                group = new PermissionGroup(resource, resource + " 资源");
                groups.put(resource, group);
                root.add(group);
            }
            group.add(new SinglePermission(permission.getPermCode(), permission.getPermName()));
        }
        return root;
    }

    /**
     * 在树上校验权限码。
     *
     * 递归交给节点自己完成，这里只做一次空值检查：root 为 null 说明调用方忘了先构建，
     * 与其抛空指针，不如给一句能看懂的话。
     */
    @Override
    public boolean checkPermission(String permCode, PermissionComponent root) {
        if (root == null) {
            throw new BusinessException("权限树为空，请先调用 buildPermissionTree 构建");
        }
        return root.checkPermission(permCode);
    }
}
