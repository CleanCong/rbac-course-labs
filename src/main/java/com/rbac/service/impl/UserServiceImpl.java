package com.rbac.service.impl;

import com.rbac.dao.RoleDao;
import com.rbac.dao.UserDao;
import com.rbac.exception.DuplicateKeyException;
import com.rbac.exception.ForeignKeyViolationException;
import com.rbac.model.Permission;
import com.rbac.model.Role;
import com.rbac.model.User;
import com.rbac.model.UserStatus;
import com.rbac.service.PermissionService;
import com.rbac.service.UserService;
import com.rbac.service.exception.BusinessException;
import com.rbac.service.exception.RoleNotFoundException;
import com.rbac.service.exception.UserNotFoundException;
import com.rbac.service.support.Validators;
import com.rbac.tx.TransactionTemplate;
import org.mindrot.jbcrypt.BCrypt;

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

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
     * 10 是 jbcrypt 的默认值，单次约几十毫秒。实验一为了演示快用了 4 轮，
     * 那只是为了让演示程序跑得快，正式的业务代码不该为了省几十毫秒牺牲强度。
     */
    private static final int BCRYPT_ROUNDS = 10;

    /** 用户数据访问接口。 */
    private final UserDao userDao;

    /** 角色数据访问接口，分配角色时用来确认角色存在。 */
    private final RoleDao roleDao;

    /** 权限服务，用来取全量权限以还原每个权限码的父节点。 */
    private final PermissionService permissionService;

    /** 事务模板，重新分配角色时使用。 */
    private final TransactionTemplate transactionTemplate;

    /**
     * 构造注入，四个依赖全部由装配层传入。
     *
     * 这里比手册示例少一个 RoleService。示例里算权限是“先查角色、再逐个角色取权限”，
     * 那是典型的 N+1：用户有 5 个角色就要发 6 次查询。实验一的 UserDao 已经提供了
     * findPermissionCodesByUserId，一条 SQL 走完四张表，再绕回角色服务没有意义。
     * 角色相关的规则仍然归 RoleService，只是“算这个人有哪些权限”这件事不需要它参与。
     */
    public UserServiceImpl(UserDao userDao, RoleDao roleDao,
                           PermissionService permissionService, TransactionTemplate transactionTemplate) {
        this.userDao = userDao;
        this.roleDao = roleDao;
        this.permissionService = permissionService;
        this.transactionTemplate = transactionTemplate;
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
            throw new UserNotFoundException("用户不存在：" + name);
        }
        if (!user.isEnabled()) {
            throw new BusinessException("用户已被禁用，无法登录：" + name);
        }
        boolean matched;
        try {
            matched = BCrypt.checkpw(raw, user.getPasswordHash());
        } catch (IllegalArgumentException e) {
            // 库里的哈希格式不合法，属于数据问题。转成业务异常，避免把 BCrypt 的内部报错抛到界面
            throw new BusinessException("账号数据异常，密码无法校验，请联系管理员", e);
        }
        if (!matched) {
            throw new BusinessException("密码错误");
        }
        return user;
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

        try {
            userDao.update(user);
        } catch (DuplicateKeyException e) {
            throw new BusinessException("用户名或邮箱已被占用", e);
        }
        return user;
    }

    /** 禁用用户。 */
    @Override
    public void disableUser(Long userId) {
        changeStatus(userId, UserStatus.DISABLED);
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
        if (userDao.findById(id) == null) {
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
     * 第一步拿到的是角色直接授予的权限码（SQL 里已经过滤掉禁用角色并去重）。
     * 第二步补上父节点：拥有 user:add 就隐含拥有 user 这一层资源，
     * 手册里把这条规则称作“子节点权限自动包含父节点权限”。
     *
     * 父节点是从 resource 列还原的，所以这里要把全部权限读一遍建映射。
     * 权限表只有几十行，一次全量读比逐个查便宜得多；
     * 如果将来权限数量上千，应当改成只查涉及到的那些资源。
     */
    @Override
    public Set<String> getUserPermissionCodes(Long userId) {
        long id = Validators.requireId(userId, "用户主键");
        if (userDao.findById(id) == null) {
            throw new UserNotFoundException("用户不存在：" + id);
        }

        List<String> granted = userDao.findPermissionCodesByUserId(id);
        Set<String> result = new LinkedHashSet<>(granted);

        Map<String, String> parentOf = new HashMap<>();
        for (Permission permission : permissionService.findAll()) {
            parentOf.put(permission.getPermCode(), permission.getResource());
        }
        for (String code : granted) {
            // 先按权限码的层级逐级向上补，user:add:batch 会补出 user:add 与 user
            result.addAll(ancestorsOf(code));
            // 再用权限表里的 resource 补一次。resource 是权威值，万一权限码的命名不规范
            // （比如码写成 u:add 而归在 user 资源下），光靠字符串切分补不出 user
            String resource = parentOf.get(code);
            if (resource != null && !resource.isEmpty()) {
                result.add(resource);
            }
        }
        return result;
    }

    /**
     * 沿权限码的层级向上收集父节点。
     *
     * 权限码用冒号分层：user:add 的父是 user，user:add:batch 的父是 user:add、再往上是 user。
     * 逐级截断直到没有冒号为止，所以不管将来加多少层都能覆盖，不需要改这段代码。
     *
     * 只截到第一个冒号之前，不会切出空串；也没有把自身放进结果，调用方传进来的已经包含自己了。
     */
    private static Set<String> ancestorsOf(String permCode) {
        Set<String> ancestors = new LinkedHashSet<>();
        int index = permCode.lastIndexOf(':');
        while (index > 0) {
            String parent = permCode.substring(0, index);
            ancestors.add(parent);
            index = parent.lastIndexOf(':');
        }
        return ancestors;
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
    }
}
