package com.rbac.service.impl;

import com.rbac.dao.PermissionDao;
import com.rbac.exception.DuplicateKeyException;
import com.rbac.model.Permission;
import com.rbac.pattern.composite.PermissionComponent;
import com.rbac.pattern.composite.PermissionComponentSafe;
import com.rbac.pattern.composite.PermissionTreeBuilder;
import com.rbac.service.PermissionService;
import com.rbac.service.exception.BusinessException;
import com.rbac.service.support.PermissionCache;
import com.rbac.service.support.Validators;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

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

    /**
     * 权限树允许的最大层级。
     *
     * 32 层远超声实际需要（现在三层），它的作用不是限制业务，而是给递归和环检测划一条止损线：
     * 数据一旦因为误操作成环，往上走会永远到不了头，没有上限就是线程挂死而不是报错。
     */
    private static final int MAX_TREE_DEPTH = 32;

    /** 组节点的动作占位符。action 等于它的就是组，不代表具体动作。 */
    private static final String GROUP_ACTION = "*";

    /** 权限数据访问接口，由构造器注入。 */
    private final PermissionDao permissionDao;

    /**
     * 全量权限的缓存。
     *
     * 权限表是典型的读多写少：建树、算权限、校验路径都要把它整份读出来，
     * 而它一个月也改不了几次。缓存一份能省掉大量重复查询。
     *
     * 用 volatile 而不是加锁：两个线程同时发现版本过期、各读一遍库，结果是一样的，
     * 多读一次不影响正确性，比争锁便宜。
     */
    private volatile List<Permission> cachedAll = List.of();

    /** 缓存对应的版本号，和 PermissionCache.version() 比对决定要不要重建。 */
    private volatile long cachedVersion = -1;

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

        // 组节点和叶子的命名规则不同：组用资源名（user），叶子用 resource:action（user:add）。
        // 早期这里只校验后一种，导致"新建分组"根本走不通，动态管理也就无从谈起。
        if (GROUP_ACTION.equals(action)) {
            if (!resource.equals(code)) {
                throw new BusinessException("组节点的权限码应等于资源名：应为 " + resource + "，实际为 " + code);
            }
        } else {
            String expected = resource + ":" + action;
            if (!expected.equals(code)) {
                throw new BusinessException("权限码与资源、动作不一致：应为 " + expected + "，实际为 " + code);
            }
        }

        // 挂到已有节点下面时，父节点必须是组：叶子下面不能再长东西
        if (permission.getParentId() != null) {
            Permission parent = permissionDao.findById(permission.getParentId());
            if (parent == null) {
                throw new BusinessException("父权限不存在：" + permission.getParentId());
            }
            if (!GROUP_ACTION.equals(parent.getAction())) {
                throw new BusinessException("只能挂到组节点下面，目标不是组：" + parent.getPermCode());
            }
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
        PermissionCache.invalidate();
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
        PermissionCache.invalidate();
        return permissionDao.findById(id);
    }

    /** 删除权限。已分配给角色的关联记录由外键级联删除。 */
    @Override
    public void deletePermission(Long permissionId) {
        long id = Validators.requireId(permissionId, "权限主键");
        Permission target = permissionDao.findById(id);
        if (target == null) {
            throw new BusinessException("权限不存在：" + id);
        }

        // 外键写的是 ON DELETE CASCADE，直接删会把整棵子树一起带走。
        // 那是一次不可见的破坏性操作，界面上只点了一下"删除"，下面几十条权限就没了。
        // 这里拦住，要求调用方先把子节点移走或显式删除，把决定权留在人手里。
        for (Permission other : permissionDao.findAll()) {
            if (Long.valueOf(id).equals(other.getParentId())) {
                throw new BusinessException("该权限下还有子节点，请先移走或删除子节点："
                        + target.getPermCode());
            }
        }
        permissionDao.deleteById(id);
        PermissionCache.invalidate();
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
        long version = PermissionCache.version();
        if (version != cachedVersion) {
            cachedAll = List.copyOf(permissionDao.findAll());
            cachedVersion = version;
        }
        return cachedAll;
    }

    /**
     * 构建权限树（透明式）。
     *
     * 父子关系由 permissions.parent_id 决定，建树的具体算法在 PermissionTreeBuilder 里。
     * 这里只做一件事：把“数据为空”“父节点不存在”这类状态异常翻译成业务异常，
     * 让上层看到的仍然是同一套 BusinessException。
     */
    @Override
    public PermissionComponent buildPermissionTree() {
        try {
            // 走 findAll() 的缓存，不直接打 DAO：建树是 hasPermission 的高频路径，
            // 每次重新查一遍权限表会让实验二的权限缓存形同虚设。
            return PermissionTreeBuilder.build(findAll());
        } catch (IllegalStateException e) {
            throw new BusinessException(e.getMessage(), e);
        }
    }

    /** 构建权限树（安全式）。与上面同一份数据、同一个算法，只是节点类型不同。 */
    @Override
    public PermissionComponentSafe buildPermissionTreeSafe() {
        try {
            return PermissionTreeBuilder.buildSafe(findAll());
        } catch (IllegalStateException e) {
            throw new BusinessException(e.getMessage(), e);
        }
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

    /**
     * 沿路径逐级往下走，返回终点节点。
     *
     * 第一段必须匹配根节点自己的标识，后面每一段在上一层的子节点里找。
     * 每一段都用 trim 去掉空白，是因为人在写路径时容易带上空格，
     * 而这类输入错误如果表现为"权限明明在却校验不过"，排查成本很高。
     */
    @Override
    public PermissionComponent findByPath(String path, PermissionComponent root) {
        if (root == null) {
            throw new BusinessException("权限树为空，请先调用 buildPermissionTree 构建");
        }
        if (path == null || path.trim().isEmpty()) {
            return null;
        }

        String[] segments = path.split(":");
        for (int i = 0; i < segments.length; i++) {
            segments[i] = segments[i].trim();
        }
        if (!root.getPathSegment().equals(segments[0])) {
            return null;
        }

        PermissionComponent current = root;
        for (int i = 1; i < segments.length; i++) {
            PermissionComponent next = null;
            for (PermissionComponent child : current.getChildren()) {
                if (child.getPathSegment().equals(segments[i])) {
                    next = child;
                    break;
                }
            }
            if (next == null) {
                return null;
            }
            current = next;
        }
        return current;
    }

    /** 路径校验就是"走得到终点"。走不到说明中间某一级缺了，或者终点根本不存在。 */
    @Override
    public boolean checkPath(String path, PermissionComponent root) {
        return findByPath(path, root) != null;
    }

    /**
     * 移动节点。
     *
     * 三个检查都在写库之前做完：节点在不在、目标父节点是不是组、目标是不是自己的子孙。
     * 第三条最要紧，它防的是环——把 system 挂到 user 下面之后，user 的祖先链会绕回自己，
     * 之后任何一次 getPermissionPath 都会在里面转圈，表现为接口直接卡死。
     */
    @Override
    public Permission movePermission(Long permissionId, Long newParentId) {
        long id = Validators.requireId(permissionId, "权限主键");
        Permission node = permissionDao.findById(id);
        if (node == null) {
            throw new BusinessException("权限不存在：" + id);
        }

        if (newParentId != null) {
            long parentId = Validators.requireId(newParentId, "父权限主键");
            Permission parent = permissionDao.findById(parentId);
            if (parent == null) {
                throw new BusinessException("目标父节点不存在：" + parentId);
            }
            if (!GROUP_ACTION.equals(parent.getAction())) {
                throw new BusinessException("只能移动到组节点下面，目标不是组：" + parent.getPermCode());
            }
            ensureNoCycle(id, parent.getPermCode(), parentId);
        }

        if (!permissionDao.updateParent(id, newParentId)) {
            throw new BusinessException("移动失败，权限可能已被删除：" + id);
        }
        PermissionCache.invalidate();
        return permissionDao.findById(id);
    }

    /**
     * 环检测：从目标父节点往上走，看会不会撞到自己。
     *
     * 会撞到就说明目标在自己的子树里，移过去就成环了。
     * 加深度上限是兜底：万一数据本来就是坏的（已经成环），这个循环得有出口。
     */
    private void ensureNoCycle(long id, String parentCode, long newParentId) {
        if (newParentId == id) {
            throw new BusinessException("不能把节点挂到它自己下面");
        }
        Long cursor = newParentId;
        int depth = 0;
        while (cursor != null) {
            if (cursor == id) {
                throw new BusinessException("不能把节点移动到它自己的子树下：" + parentCode);
            }
            if (++depth > MAX_TREE_DEPTH) {
                throw new BusinessException("权限层级超过上限 " + MAX_TREE_DEPTH + "，可能存在环形结构");
            }
            Permission parent = permissionDao.findById(cursor);
            cursor = parent == null ? null : parent.getParentId();
        }
    }
}
