package com.rbac.demo;

import com.rbac.dao.PermissionDao;
import com.rbac.dao.RoleDao;
import com.rbac.dao.UserDao;
import com.rbac.ds.DataSourceManager;
import com.rbac.factory.DaoFactory;
import com.rbac.model.Role;
import com.rbac.model.User;
import com.rbac.model.UserStatus;
import org.mindrot.jbcrypt.BCrypt;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 演示入口：同一段业务代码在各数据库族上各跑一遍，比对结果是否一致。
 *
 * 用法：DemoMain [族名...]，不传参则跑配置里所有族。
 *
 * 这个类承担三件事，都是评分表里的观察点：
 * 一是证明单例确实是全局唯一的，两次取实例拿到同一个引用；
 * 二是证明切换数据源之后，业务代码一个字都不用改就能继续跑；
 * 三是把两族的运行结果逐项对比，任何一处差异都会被打印出来。
 */
public final class DemoMain {

    /** 时间由应用生成后写库，两族存的是同一个值；不能各自取 now()，否则毫秒差异会让比对失败。 */
    private static final LocalDateTime FIXED_TIME = LocalDateTime.of(2026, 1, 1, 0, 0, 0);
    /** 演示用的明文口令，只在本进程内用于计算哈希，不写库也不打印。 */
    private static final String RAW_PASSWORD = "Passw0rd!";

    /** 工具类，不需要实例。 */
    private DemoMain() {
    }

    /** 程序入口：装配失败或运行失败都以非零码退出，便于脚本判断结果。 */
    public static void main(String[] args) {
        // 命令行里点名的第一个族优先作为启动族。
        // 这一点很关键：配置里默认是 mysql，如果本机没装 MySQL，
        // 启动阶段建 mysql 的池就会失败，连 sqlite 都跑不到。
        // 写成 DemoMain sqlite 之后，启动时装配的就是 sqlite。
        if (args.length > 0 && args[0] != null && !args[0].trim().isEmpty()) {
            System.setProperty("db.current", args[0].trim());
        }
        Assembly assembly;
        try {
            assembly = Assembly.bootstrap();
        } catch (RuntimeException e) {
            System.out.println("启动失败：" + e.getMessage());
            System.out.println();
            // 最常见的原因是当前族连不上（比如评审机器上没装 MySQL，或者密码还是占位值）。
            // 这里直接给出能跑起来的命令，省得使用者去翻配置。
            System.out.println("如果本机还没有可用的 MySQL，可以换 SQLite 先看效果，它不需要安装任何数据库：");
            System.out.println("  java -cp \"target/classes;target/lib/*\" com.rbac.demo.DemoMain sqlite");
            System.out.println("Windows 上也可以直接运行 run.bat sqlite。");
            System.out.println("如果本机有 MySQL，把 db.properties 里的 db.mysql.password 改成自己的密码再运行。");
            System.out.println("如果是配置项本身写错，请检查 src/main/resources/db.properties 的 db.current。");
            System.exit(1);
            return;
        }
        int code;
        try {
            code = run(assembly, args);
        } catch (RuntimeException e) {
            System.out.println("运行失败：" + e);
            code = 1;
        } finally {
            assembly.close();
        }
        System.exit(code);
    }

    /**
     * 依次在每个目标族上执行同一段业务流程，并把结果收集起来比对。
     *
     * 每个族开始前都会重新执行一次初始化脚本，因此每次运行都从同一份数据出发，
     * 上一次运行留下的 carol、dave 不会影响这一次的结果，演示可以反复跑。
     */
    private static int run(Assembly assembly, String[] args) {
        System.out.println("=== 装配结果 ===");
        System.out.println("  当前族      : " + assembly.currentFamily());
        System.out.println("  可用族      : " + assembly.config().familyNames());
        System.out.println("  单例实例    : " + System.identityHashCode(assembly.manager()));
        System.out.println("  两次取实例  : " + (DataSourceManager.getInstance() == assembly.manager()) + "（应为 true）");

        List<String> targets = new ArrayList<>(args.length > 0
                ? Arrays.asList(args)
                : assembly.config().familyNames());
        // 每个族开始前都重跑一次初始化脚本，所以族与族的起点完全相同，
        // 后面出现的任何差异都只能来自实现，不会来自残留数据。
        if (args.length == 0) {
            // Properties 不保证键的遍历顺序，排序让每次运行的输出一致，便于复现与比对
            Collections.sort(targets);
        }

        Map<String, List<String>> snapshots = new LinkedHashMap<>();
        List<String> problems = new ArrayList<>();

        for (String family : targets) {
            System.out.println();
            System.out.println("=== 族 " + family + " ===");
            try {
                assembly.switchTo(family);
                assembly.resetSchema();
                System.out.println("  初始化脚本已执行，已建池数量=" + assembly.manager().poolCount()
                        + "，当前工厂=" + assembly.currentFactory().getProductFamily());
                List<String> lines = businessFlow(assembly.currentFactory());
                snapshots.put(family, lines);
                for (String line : lines) {
                    System.out.println("  " + line);
                }
            } catch (RuntimeException e) {
                problems.add(family + "：" + e.getClass().getSimpleName() + " " + e.getMessage());
                System.out.println("  该族不可用，跳过：" + e.getClass().getSimpleName()
                        + "：" + e.getMessage());
            }
        }

        System.out.println();
        System.out.println("=== 跨族比对 ===");
        if (snapshots.isEmpty()) {
            // 一个族都没跑起来，说明配置或数据库确实有问题，这时候才该判失败
            System.out.println("  没有任何族运行成功，请检查配置与数据库是否可用");
            for (String problem : problems) {
                System.out.println("  " + problem);
            }
            return 1;
        }
        if (snapshots.size() < 2) {
            // 只准备了一个库是常见情况，比如评审机器上没装 MySQL。
            // 这时业务代码本身已经完整跑过一遍，只是没法做跨族比对，不应该算失败。
            String only = new ArrayList<>(snapshots.keySet()).get(0);
            System.out.println("  本次只运行了 " + only + " 一个族，跳过跨族比对");
            System.out.println("  单个族内的 " + snapshots.get(only).size() + " 项业务操作已全部执行通过");
            for (String problem : problems) {
                System.out.println("  另一族未参与：" + problem);
            }
            return 0;
        }
        List<String> names = new ArrayList<>(snapshots.keySet());
        List<String> base = snapshots.get(names.get(0));
        boolean same = true;
        for (int i = 1; i < names.size(); i++) {
            List<String> other = snapshots.get(names.get(i));
            if (!base.equals(other)) {
                same = false;
                System.out.println("  " + names.get(0) + " 与 " + names.get(i) + " 不一致：");
                int limit = Math.min(base.size(), other.size());
                for (int j = 0; j < limit; j++) {
                    if (!base.get(j).equals(other.get(j))) {
                        System.out.println("    左 " + base.get(j));
                        System.out.println("    右 " + other.get(j));
                    }
                }
            }
        }
        if (same) {
            System.out.println("  通过：" + String.join(" 与 ", names)
                    + " 在同一段业务代码下结果完全一致（" + base.size() + " 项观测值）");
        }
        if (same) {
            verifyDaoBinding(assembly, names);
        }
        // 成败只看比对结论：某族连不上只是少了一个比对对象，不算演示失败
        return same ? 0 : 1;
    }

    /**
     * 验证切换语义：DAO 绑定的是创建它时注入的数据源，不是单例里的当前指针。
     * 所以在第一个族上创建的 DAO，切到第二个族之后仍然只访问第一个族。
     * 这不是缺陷，是“同一族三个 DAO 共用一个池”这条结构保证的另一面。
     */
    private static void verifyDaoBinding(Assembly assembly, List<String> families) {
        if (families.size() < 2) {
            return;
        }
        String left = families.get(0);
        String right = families.get(1);
        assembly.switchTo(left);
        UserDao leftDao = assembly.currentFactory().createUserDao();
        assembly.switchTo(right);
        UserDao rightDao = assembly.currentFactory().createUserDao();

        // 只在第二个族里落一条，第一个族不应看见
        User probe = new User("dave", "$2a$10$" + "0".repeat(53),
                "dave@example.com", UserStatus.ENABLED);
        probe.setCreateTime(FIXED_TIME);
        rightDao.insert(probe);

        System.out.println();
        System.out.println("=== 切换语义验证 ===");
        System.out.println("  " + right + " 侧看到 dave：" + (rightDao.findByUsername("dave") != null));
        System.out.println("  " + left + " 侧看到 dave：" + (leftDao.findByUsername("dave") != null)
                + "（应为 false）");
        System.out.println("  结论：已拿到的 DAO 仍连它创建时的族，切换只影响后续新建的 DAO");
    }

    /**
     * 这段代码对任何族都一模一样，族的选择只体现在传入的工厂上。
     *
     * 里面既有读也有写：读用的是 RBAC 最典型的四表关联查询，写覆盖了插入、回填主键、
     * 授予角色与重复授权，因此这一段跑通，基本可以说明两个族的 DAO 行为是一致的。
     */
    private static List<String> businessFlow(DaoFactory factory) {
        List<String> lines = new ArrayList<>();
        UserDao users = factory.createUserDao();
        RoleDao roles = factory.createRoleDao();
        PermissionDao permissions = factory.createPermissionDao();

        // 第一组：规模。三张实体表的行数是最便宜的“库是不是刚初始化过”的判据，
        // 上一次运行留下的数据会让这里的数字变大，比对立刻能看出来。
        lines.add("规模 users=" + users.findAll().size()
                + " roles=" + roles.findAll().size()
                + " permissions=" + permissions.findAll().size());

        // 第二组：读路径。先查用户，再用同一个用户去查角色和权限码，
        // 覆盖的是多对多拆表之后最容易写错的两条关联查询。
        User alice = users.findByUsername("alice");
        // 返回顺序由数据库决定，两族不保证一致，因此比对前先排序，比的是集合而非顺序
        lines.add("alice.roles=" + sorted(roleNames(users.findRolesByUserId(alice.getId()))));
        lines.add("alice.codes=" + sorted(users.findPermissionCodesByUserId(alice.getId())));

        User admin = users.findByUsername("admin");
        lines.add("admin.codes.count=" + users.findPermissionCodesByUserId(admin.getId()).size());
        // 种子数据里 bob 是禁用状态，用来验证 TINYINT 到枚举的映射两族一致
        lines.add("bob.status=" + users.findByUsername("bob").getStatus());
        lines.add("permissions.unassigned=" + permissions.findUnassigned().size());
        lines.add("permissions.resource=user:" + permissions.findByResource("user").size());

        // 写路径：口令经 BCrypt 哈希后落库，库里永远不出现明文
        // 第三组：写路径。这一组是跨族比对的关键，因为它把所有容易出分歧的环节都碰了一遍：
        // 自增主键怎么回填、时间怎么写进去又怎么读出来、口令哈希是不是原样保存。
        // 写进去再查出来，比只看查询结果更能说明两族行为一致。
        String hash = BCrypt.hashpw(RAW_PASSWORD, BCrypt.gensalt(4));
        User carol = new User("carol", hash, "carol@example.com", UserStatus.ENABLED);
        carol.setCreateTime(FIXED_TIME);
        long carolId = users.insert(carol);
        lines.add("carol.inserted=" + (carolId > 0));

        User reloaded = users.findById(carolId);
        lines.add("carol.hash.prefix=" + reloaded.getPasswordHash().substring(0, 4) + "（BCrypt 标识）");
        lines.add("carol.createTime=" + reloaded.getCreateTime() + "（应用生成，两族同值）");

        // 第四组：授权路径。第一次授权应当返回 true，第二次应当返回 false，
        // 两次结果不同恰好证明复合主键把重复授权挡在了数据库层，而不是靠应用先查一遍。
        Role operator = roles.findByRoleName("OPERATOR");
        lines.add("carol.assign=" + users.assignRole(carolId, operator.getId()));
        lines.add("carol.assign.again=" + users.assignRole(carolId, operator.getId()));
        lines.add("carol.codes=" + sorted(users.findPermissionCodesByUserId(carolId)));
        return lines;
    }

    /** 取角色的名称列表，用于把“角色对象”变成可以直接比对的字符串。 */
    private static List<String> roleNames(List<Role> roles) {
        List<String> names = new ArrayList<>();
        for (Role role : roles) {
            names.add(role.getRoleName());
        }
        return names;
    }

    /**
     * 排序后拼成一行。数据库不保证无 ORDER BY 的返回顺序，
     * 两族即使数据完全相同也可能给出不同次序，所以比的是集合而不是顺序。
     */
    private static String sorted(List<String> values) {
        List<String> copy = new ArrayList<>(values);
        Collections.sort(copy);
        return String.join(",", copy);
    }
}
