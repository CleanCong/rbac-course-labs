package com.rbac.service.impl;

import com.rbac.dao.RoleDao;
import com.rbac.dao.UserDao;
import com.rbac.event.EventTypes;
import com.rbac.event.RoleChangeEvent;
import com.rbac.event.UserLoginEvent;
import com.rbac.exception.DuplicateKeyException;
import com.rbac.exception.ForeignKeyViolationException;
import com.rbac.model.Permission;
import com.rbac.model.PermissionGrant;
import com.rbac.model.Role;
import com.rbac.model.User;
import com.rbac.model.UserStatus;
import com.rbac.pattern.composite.PermissionComponent;
import com.rbac.pattern.observer.EventSubject;
import com.rbac.service.PermissionService;
import com.rbac.service.UserService;
import com.rbac.service.exception.BusinessException;
import com.rbac.service.exception.RoleNotFoundException;
import com.rbac.service.exception.UserNotFoundException;
import com.rbac.service.support.Operator;
import com.rbac.service.support.OperatorContext;
import com.rbac.service.support.PermissionCache;
import com.rbac.service.support.Validators;
import com.rbac.tx.TransactionTemplate;
import org.mindrot.jbcrypt.BCrypt;

import java.time.LocalDateTime;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 用户业务实现。
 *
 * 这是三个服务里依赖最多的一个，因为它要跨到角色那一侧：
 * 分配角色要确认角色存在，算权限要经过角色再经过权限树。
 *
 * 依赖的都是接口（UserDao、RoleDao、RoleService、PermissionService），
 * 没有一个具体实现类；将来换数据库或换权限树的实现，这个类都不用改。
 */
public final class UserServiceImpl implements UserService {

    /**
     * BCrypt 的计算轮数。
     *
     * 10 是 jbcrypt 的默认值，单次约几十毫秒。
     */
    private static final int BCRYPT_ROUNDS = 10;

    /** 用户数据访问接口。 */
    private final UserDao userDao;

    /** 角色数据访问接口，分配角色时用来确认角色存在。 */
    private final RoleDao roleDao;

    /** 权限服务，用来取全量权限以还原每个权限码的父节点。 */
    private final PermissionService permissionService;

    /**
     * 用户权限集合的缓存，key 是用户主键。
     *
     * 这个计算比"读一次权限表"贵得多：要跑一次四表关联、把整张权限表读出来建父子索引、
     * 展开授予、展开拒绝。一个页面渲染几十个按钮就可能算几十遍，缓存收益很明显。
     *
     * 代价是一致性：缓存和"权限变更实时生效"天然冲突。这里靠 PermissionCache 的版本号兜住，
     * 任何写操作都会让整份缓存作废，所以最坏情况只多活一次请求。
     */
    private final Map<Long, Set<String>> codesCache = new ConcurrentHashMap<>();

    /** 缓存对应的版本号。 */
    private volatile long codesVersion = -1;

    /** 事务模板，重新分配角色时使用。 */
    private final TransactionTemplate transactionTemplate;

    /** 事件主题，登录与角色分配之后在这里发布事件。 */
    private final EventSubject eventSubject;

    /**
     * 构造注入，五个依赖全部由装配层传入。
     *
     * 这里比手册示例少一个 RoleService。示例里算权限是“先查角色、再逐个角色取权限”，
     * 那是典型的 N+1：用户有 5 个角色就要发 6 次查询。实验一的 UserDao 已经提供了
     * findPermissionCodesByUserId，一条 SQL 走完四张表，再绕回角色服务没有意义。
     * 角色相关的规则仍然归 RoleService，只是“算这个人有哪些权限”这件事不需要它参与。
     */
    public UserServiceImpl(UserDao userDao, RoleDao roleDao,
                           PermissionService permissionService, TransactionTemplate transactionTemplate,
                           EventSubject eventSubject) {
        this.userDao = userDao;
        this.roleDao = roleDao;
        this.permissionService = permissionService;
        this.transactionTemplate = transactionTemplate;
        this.eventSubject = Objects.requireNonNull(eventSubject, "事件主题不能为空");
    }

    /**
     * 注册用户。
     *
     * 顺序是：校验格式 → 查重名 → 加密 → 落库。加密放在查重之后，
     * 因为 BCrypt 一次几十毫秒，重名的情况下没必要算；放在落库之前则是必须的，
     * 一旦顺序颠倒就会出现明文进库。
     *
     * 插入处的 DuplicateKeyException 不能省：先查后插在并发下挡不住同名注册，
     * 两个请求同时查到“没有”，然后一个成功一个撞唯一约束。
     */
    @Override
    public User register(User user) {
        if (user == null) {
            throw new BusinessException("注册信息不能为空");
        }
        String username = Validators.requireUsername(user.getUsername());
        String email = Validators.requireEmail(user.getEmail());
        String rawPassword = Validators.requirePassword(user.getPlainPassword());

        if (userDao.findByUsername(username) != null) {
            throw new BusinessException("用户名已存在：" + username);
        }

        user.setUsername(username);
        user.setEmail(email);
        user.setPasswordHash(BCrypt.hashpw(rawPassword, BCrypt.gensalt(BCRYPT_ROUNDS)));
        user.setPlainPassword(null);
        user.setStatus(UserStatus.ENABLED);
        if (user.getCreateTime() == null) {
            user.setCreateTime(LocalDateTime.now().withNano(0));
        }

        try {
            userDao.insert(user);
        } catch (DuplicateKeyException e) {
            throw new BusinessException("用户名或邮箱已被占用", e);
        }
        return user;
    }

    /**
     * 登录认证。
     *
     * 用户不存在与密码错误给的是两种不同的异常，但提示语都刻意模糊到“不存在”或“密码错误”为止，
     * 不透露“这个用户名存在、只是密码不对”之外的信息——真实系统里通常连这一点都要合并，
     * 以免被用来枚举账号。这里保留区分是为了让课程演示能看出异常分类的作用。
     */
    @Override
    public User login(String username, String password) {
        String name = Validators.requireText(username, "用户名");
        String raw = Validators.requireText(password, "密码");
        User user = userDao.findByUsername(name);
        if (user == null) {
            publishLogin(EventTypes.LOGIN_FAILURE, null, name, "用户不存在");
            throw new UserNotFoundException("用户不存在：" + name);
        }
        if (!user.isEnabled()) {
            publishLogin(EventTypes.LOGIN_FAILURE, user.getId(), user.getUsername(), "用户已被禁用");
            throw new BusinessException("用户已被禁用，无法登录：" + name);
        }
        boolean matched;
        try {
            matched = BCrypt.checkpw(raw, user.getPasswordHash());
        } catch (IllegalArgumentException e) {
            // 库里的哈希格式不合法，属于数据问题。转成业务异常，避免把 BCrypt 的内部报错抛到界面
            publishLogin(EventTypes.LOGIN_FAILURE, user.getId(), user.getUsername(), "账号数据异常");
            throw new BusinessException("账号数据异常，密码无法校验，请联系管理员", e);
        }
        if (!matched) {
            publishLogin(EventTypes.LOGIN_FAILURE, user.getId(), user.getUsername(), "密码错误");
            throw new BusinessException("密码错误");
        }
        publishLogin(EventTypes.LOGIN_SUCCESS, user.getId(), user.getUsername(), null);
        return user;
    }

    /**
     * 发布登录事件。
     *
     * 失败分支也要发：审计关心的是“有人尝试过”，告警关心的是“连续失败了几次”，
     * 这两件事都不会因为登录没成功就不存在。reason 只在失败时带。
     */
    private void publishLogin(String type, Long operatorId, String operatorName, String reason) {
        UserLoginEvent event = new UserLoginEvent(type, this, operatorId, operatorName);
        if (reason != null) {
            event.addDetail("reason", reason);
        }
        eventSubject.notifyListeners(event);
    }

    /**
     * 修改用户资料。
     *
     * 三处要小心：改名要排除自己（否则“改成原来的名字”会被判成重名）、
     * 没给新口令时必须沿用旧哈希（否则会把密码清空）、
     * 状态没传时沿用原值（否则一次改邮箱就把禁用账号放开了）。
     */
    @Override
    public User updateUser(User user) {
        if (user == null) {
            throw new BusinessException("用户信息不能为空");
        }
        long id = Validators.requireId(user.getId(), "用户主键");
        User existing = userDao.findById(id);
        if (existing == null) {
            throw new UserNotFoundException("用户不存在：" + id);
        }

        String username = Validators.requireUsername(user.getUsername());
        String email = Validators.requireEmail(user.getEmail());
        User sameName = userDao.findByUsername(username);
        if (sameName != null && !sameName.getId().equals(id)) {
            throw new BusinessException("用户名已被占用：" + username);
        }

        user.setUsername(username);
        user.setEmail(email);
        String rawPassword = user.getPlainPassword();
        if (rawPassword != null && !rawPassword.trim().isEmpty()) {
            user.setPasswordHash(BCrypt.hashpw(Validators.requirePassword(rawPassword),
                    BCrypt.gensalt(BCRYPT_ROUNDS)));
            user.setPlainPassword(null);
        } else {
            user.setPasswordHash(existing.getPasswordHash());
        }
        if (user.getStatus() == null) {
            user.setStatus(existing.getStatus());
        }
        user.setCreateTime(existing.getCreateTime());

        // 改资料也能顺手改状态。状态一变，这个人算出来的权限就作废了，
        // 不清缓存的话，禁用之后还会拿到旧集合，直到下一次授权变更才被动刷新。
        boolean statusChanged = user.getStatus() != existing.getStatus();

        try {
            userDao.update(user);
        } catch (DuplicateKeyException e) {
            throw new BusinessException("用户名或邮箱已被占用", e);
        }
        if (statusChanged) {
            codesCache.remove(id);
        }
        return user;
    }

    /** 禁用用户。 */
    @Override
    public void disableUser(Long userId) {
        changeStatus(userId, UserStatus.DISABLED);
    }

    /** 删除用户。用户角色关系由外键级联删除，这里只删主表一行。 */
    @Override
    public void deleteUser(Long userId) {
        long id = Validators.requireId(userId, "用户主键");
        if (userDao.findById(id) == null) {
            throw new UserNotFoundException("用户不存在：" + id);
        }
        if (!userDao.deleteById(id)) {
            throw new UserNotFoundException("用户不存在：" + id);
        }
        // 用户没了，算过的权限集合必须作废；其他用户的权限不受影响
        codesCache.remove(id);
    }

    /** 启用用户。 */
    @Override
    public void enableUser(Long userId) {
        changeStatus(userId, UserStatus.ENABLED);
    }

    /** 按主键查，找不到抛 UserNotFoundException。 */
    @Override
    public User findById(Long userId) {
        long id = Validators.requireId(userId, "用户主键");
        User user = userDao.findById(id);
        if (user == null) {
            throw new UserNotFoundException("用户不存在：" + id);
        }
        return user;
    }

    /** 按关键字分页查询，页码从 1 开始。 */
    @Override
    public List<User> findUsersByCondition(String keyword, int page, int size) {
        Validators.requirePage(page, size);
        return userDao.findByCondition(keyword, (page - 1) * size, size);
    }

    /** 统计总数。 */
    @Override
    public long countUsersByCondition(String keyword) {
        return userDao.countByCondition(keyword);
    }

    /**
     * 重新分配用户的角色。
     *
     * 先确认用户与每个角色都存在，再进事务。校验放在事务外是有意的：
     * 参数不合法属于调用方的问题，没必要占用一个连接、开一次事务再回滚。
     */
    @Override
    public void assignRolesToUser(Long userId, List<Long> roleIds) {
        long id = Validators.requireId(userId, "用户主键");
        User user = userDao.findById(id);
        if (user == null) {
            throw new UserNotFoundException("用户不存在：" + id);
        }

        List<Long> targets = roleIds == null ? List.of() : roleIds;
        for (Long roleId : targets) {
            long rid = Validators.requireId(roleId, "角色主键");
            if (roleDao.findById(rid) == null) {
                throw new RoleNotFoundException("角色不存在：" + rid);
            }
        }

        transactionTemplate.run(() -> {
            userDao.deleteRolesByUserId(id);
            for (Long roleId : targets) {
                try {
                    userDao.assignRole(id, roleId);
                } catch (ForeignKeyViolationException e) {
                    // 校验发生在事务外，这期间角色可能被别的请求删掉了。
                    // 外键异常对用户没有意义，翻译成“角色不存在”，同时让事务回滚，
                    // 否则这个用户会被清空角色之后停在半路。
                    throw new RoleNotFoundException("角色已被删除，无法分配：" + roleId);
                }
            }
        });
        PermissionCache.invalidate();

        // 提交之后再通知。事件里带的是目标用户，操作人从上下文取，两者不是一个人。
        Operator operator = OperatorContext.currentOrSystem();
        RoleChangeEvent event = new RoleChangeEvent(
                targets.isEmpty() ? EventTypes.ROLE_REVOKE : EventTypes.ROLE_ASSIGN,
                this, operator.getId(), operator.getName());
        event.addDetail("targetUserId", id);
        event.addDetail("targetUsername", user.getUsername());
        event.addDetail("roleIds", targets);
        event.addDetail("roleCount", targets.size());
        eventSubject.notifyListeners(event);
    }

    /** 查用户的角色。包含被禁用的角色，界面上需要显示它们的存在与状态。 */
    @Override
    public List<Role> getUserRoles(Long userId) {
        long id = Validators.requireId(userId, "用户主键");
        if (userDao.findById(id) == null) {
            throw new UserNotFoundException("用户不存在：" + id);
        }
        return userDao.findRolesByUserId(id);
    }

    /**
     * 计算用户最终拥有的权限码。
     *
     * 四步，方向和作用都不同，混在一起会算错。
     *
     * 一是向下展开授予：角色直接授予的可能是一个组（比如 system），
     * 按"子节点自动继承父节点权限"的规则，这一组的整棵子树都归他。
     * 展开时遇到标了 override_parent 的节点就整支剪掉——那是权限定义层面规定的
     * "这条权限不参与继承，只能单独授予"。
     *
     * 二是向下展开拒绝：一条 effect = DENY 的记录同样要连带整支，
     * 否了一个组等于否掉它下面所有东西。这里不剪 override，因为 override 挡的是授予，不是拒绝。
     *
     * 三是做差集：授予集合减去拒绝集合。拒绝优先，只要有一处明确拒绝就不生效，
     * 哪怕另一个角色授予了同一条权限——否则多加一个角色就能绕过禁止。
     *
     * 四是向上补祖先：拿到 user:add 之后把 user、system 也补进去。
     * 向下传的是授权，向上补的是菜单渲染需要的路径标识，两个方向不对称：
     * 有 user:add 说明能进用户模块，但有 user 不代表能增删改。
     */
    @Override
    public Set<String> getUserPermissionCodes(Long userId) {
        long id = Validators.requireId(userId, "用户主键");
        User user = userDao.findById(id);
        if (user == null) {
            throw new UserNotFoundException("用户不存在：" + id);
        }
        if (!user.isEnabled()) {
            // 禁用用户的权限集合按空处理。登录已经被挡住了，这里必须再挡一次：
            // hasPermission 和权限代理都会直接问这个方法，只挡登录等于只挡了一个入口。
            // 判断放在缓存之前，否则禁用前算好的那一份会原样返回，等于没改。
            codesCache.remove(id);
            return Set.of();
        }

        long version = PermissionCache.version();
        if (version != codesVersion) {
            // 版本变了就整份作废再重建。这里不加锁：两个线程同时清空、同时重算，
            // 结果一样，多算一次比争锁便宜。
            codesCache.clear();
            codesVersion = version;
        }
        return codesCache.computeIfAbsent(id, this::computePermissionCodes);
    }

    /**
     * 真正算权限的地方，被缓存包在外面。
     *
     * 返回值包成不可变的：缓存里存的是同一份对象，如果调用方能改它，
     * 下一个拿到的人看到的就是被改过的内容，这种问题排查起来非常痛苦。
     */
    private Set<String> computePermissionCodes(long id) {
        List<PermissionGrant> grants = userDao.findPermissionGrants(id);
        if (grants.isEmpty()) {
            return Set.of();
        }

        Map<Long, Permission> byId = new LinkedHashMap<>();
        Map<Long, List<Permission>> childrenOf = new HashMap<>();
        for (Permission permission : permissionService.findAll()) {
            byId.put(permission.getId(), permission);
            if (permission.getParentId() != null) {
                childrenOf.computeIfAbsent(permission.getParentId(), key -> new ArrayList<>())
                        .add(permission);
            }
        }

        Set<Long> grantedIds = new LinkedHashSet<>();
        Set<Long> deniedIds = new LinkedHashSet<>();
        for (PermissionGrant grant : grants) {
            if (grant.isDenied()) {
                deniedIds.add(grant.getPermission().getId());
            } else {
                grantedIds.add(grant.getPermission().getId());
            }
        }

        // 直接授予的 id 单独留一份：override 标记只挡"从祖先继承来的"，挡不住直接授予
        Set<Long> effective = new LinkedHashSet<>(grantedIds);
        for (Long grantedId : grantedIds) {
            Permission permission = byId.get(grantedId);
            if (permission != null && !permission.isLeaf()) {
                inherit(grantedId, childrenOf, grantedIds, effective, true);
            }
        }

        Set<Long> deniedAll = new LinkedHashSet<>(deniedIds);
        for (Long deniedId : deniedIds) {
            Permission permission = byId.get(deniedId);
            if (permission != null && !permission.isLeaf()) {
                inherit(deniedId, childrenOf, deniedIds, deniedAll, false);
            }
        }
        effective.removeAll(deniedAll);

        // 向上补祖先。用 parent_id 走而不是切权限码的冒号：
        // 数据里写明的父子关系才是权威的，命名规范只是约定。
        for (Long current : new ArrayList<>(effective)) {
            Permission permission = byId.get(current);
            Long parentId = permission == null ? null : permission.getParentId();
            while (parentId != null && effective.add(parentId)) {
                Permission parent = byId.get(parentId);
                parentId = parent == null ? null : parent.getParentId();
            }
        }

        List<Long> ordered = new ArrayList<>(effective);
        ordered.sort(Comparator.naturalOrder());
        Set<String> codes = new LinkedHashSet<>();
        for (Long permissionId : ordered) {
            Permission permission = byId.get(permissionId);
            if (permission != null) {
                codes.add(permission.getPermCode());
            }
        }
        return Collections.unmodifiableSet(codes);
    }

    /**
     * 从一个节点往下收集整棵子树，把结果并进 target。
     *
     * respectOverride 决定要不要在标了 override 的节点前停下：
     * 展开授予时停（那条权限不参与继承），展开拒绝时不停（拒绝要连带整支）。
     * 被标记的节点如果本身就在起点集合里，仍然会展开——override 只切断继承，不阻止直接授予。
     *
     * 用显式栈而不是递归，带来两个好处。一是深度不再受线程栈限制，层级再深也只是多占些堆内存；
     * 二是环不再会造成死循环——target.add 返回 false 就说明这个节点已经访问过，
     * 自然不再入栈，不需要额外的深度上限去兜底。
     */
    private void inherit(Long rootId, Map<Long, List<Permission>> childrenOf,
                         Set<Long> directIds, Set<Long> target, boolean respectOverride) {
        Deque<Long> stack = new ArrayDeque<>();
        stack.push(rootId);
        while (!stack.isEmpty()) {
            Long parentId = stack.pop();
            for (Permission child : childrenOf.getOrDefault(parentId, List.of())) {
                if (respectOverride && child.isOverrideParent() && !directIds.contains(child.getId())) {
                    continue;
                }
                if (target.add(child.getId())) {
                    stack.push(child.getId());
                }
            }
        }
    }

    /**
     * 判断用户是否具有某条权限路径。
     *
     * 两个条件同时成立才算：路径在权限树里走得通，用户的权限集合里有终点那一条。
     * 前者查的是结构完整性，后者查的是授权，缺一个都会给出错误答案：
     * 只看结构，任何人对任何存在的路径都返回 true；只看集合，一个被删掉的父节点下的孤儿权限也会通过。
     */
    @Override
    public boolean hasPermission(Long userId, String path) {
        long id = Validators.requireId(userId, "用户主键");
        if (userDao.findById(id) == null) {
            throw new UserNotFoundException("用户不存在：" + id);
        }

        PermissionComponent root = permissionService.buildPermissionTree();
        PermissionComponent node = permissionService.findByPath(path, root);
        if (node == null) {
            return false;
        }
        return getUserPermissionCodes(id).contains(node.getPermCode());
    }

    /** 状态变更的共用实现。先查再改，顺带处理幂等。 */
    private void changeStatus(Long userId, UserStatus target) {
        long id = Validators.requireId(userId, "用户主键");
        User user = userDao.findById(id);
        if (user == null) {
            throw new UserNotFoundException("用户不存在：" + id);
        }
        if (user.getStatus() == target) {
            return;
        }
        user.setStatus(target);
        userDao.update(user);
        // 状态变了，这个人之前算出来的权限集合必须作废。禁用后 getUserPermissionCodes
        // 会直接返回空集，但缓存里那一份不清掉，重新启用时会先读到旧的。
        codesCache.remove(id);
    }
}
