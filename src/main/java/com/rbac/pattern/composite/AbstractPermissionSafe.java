package com.rbac.pattern.composite;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * 安全式组合模式的公共基类。
 *
 * 与 {@link AbstractPermission} 做同一件事：记住父节点，据此倒推路径。
 * 之所以不能直接复用那个基类，是因为两个接口的 getChildren 返回类型不同，
 * 泛型不兼容，硬凑反而要引入通配符把代码搞复杂。
 *
 * 两套基类加起来不到四十行，重复的代价小于把类型系统绕晕的代价。
 */
non-sealed abstract class AbstractPermissionSafe implements PermissionComponentSafe {

    /** 路径回推允许的最大层数。与透明式那边同一个道理。 */
    private static final int MAX_PATH_LENGTH = 64;

    /** 父节点。根节点为 null。只在挂载时由父节点写入。 */
    private PermissionComponentSafe parent;

    /** 是否切断父级授权下传。与透明式那一套的含义相同。 */
    private final boolean overrideParent;

    /** 默认不切断继承。 */
    protected AbstractPermissionSafe() {
        this(false);
    }

    /** 指定是否切断父级授权下传。 */
    protected AbstractPermissionSafe(boolean overrideParent) {
        this.overrideParent = overrideParent;
    }

    /** 是否切断父级授权下传。 */
    @Override
    public final boolean isOverrideParent() {
        return overrideParent;
    }

    /** 由父节点在挂载子节点时调用。 */
    protected final void linkTo(AbstractPermissionSafe newParent) {
        this.parent = newParent;
    }

    /** 取父节点。 */
    protected final PermissionComponentSafe parent() {
        return parent;
    }

    /** 从根到当前节点的路径，做法与透明式一致：往上走完再反转。 */
    @Override
    public List<String> getPermissionPath() {
        List<String> path = new ArrayList<>();
        AbstractPermissionSafe current = this;
        while (current != null) {
            path.add(current.getPermCode());
            // 环会在这里变成死循环，加个上限把它变成异常
            if (path.size() > MAX_PATH_LENGTH) {
                throw new IllegalStateException("权限路径超过 " + MAX_PATH_LENGTH
                        + " 层，父子关系可能存在环形结构：" + getPermCode());
            }
            current = (AbstractPermissionSafe) current.parent;
        }
        Collections.reverse(path);
        return path;
    }
}
