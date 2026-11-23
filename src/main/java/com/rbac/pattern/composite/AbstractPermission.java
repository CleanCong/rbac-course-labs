package com.rbac.pattern.composite;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * 透明式组合模式的公共基类。
 *
 * 只做一件事：记住自己的父节点，并据此倒推出从根到自己的路径。
 *
 * 为什么需要父引用：{@code getPermissionPath()} 是从“自己”出发往上找祖先，
 * 但组合模式里节点天然只有子节点列表，没有父指针。挂载子节点时顺手把它记下来，
 * 这个方法才实现得了。这也是组合模式里唯一一处“子节点反向依赖父节点”的地方，
 * 除此之外节点之间是纯粹的树形单向关系。
 */
non-sealed abstract class AbstractPermission implements PermissionComponent {

    /** 路径回推允许的最大层数。超过它基本可以断定父子关系成环了。 */
    private static final int MAX_PATH_LENGTH = 64;

    /** 父节点。根节点为 null。只在挂载时由父节点写入。 */
    private PermissionComponent parent;

    /**
     * 是否切断父级授权下传。
     *
     * 放在基类而不是各个子类里，是因为它跟"节点长什么样"无关，
     * 组和叶子都可能有这个标记，判断逻辑也只有一处。
     */
    private final boolean overrideParent;

    /** 默认不切断继承。 */
    protected AbstractPermission() {
        this(false);
    }

    /** 指定是否切断父级授权下传。 */
    protected AbstractPermission(boolean overrideParent) {
        this.overrideParent = overrideParent;
    }

    /** 是否切断父级授权下传。 */
    @Override
    public final boolean isOverrideParent() {
        return overrideParent;
    }

    /** 由父节点在挂载子节点时调用，建立反向引用。 */
    protected final void linkTo(AbstractPermission newParent) {
        this.parent = newParent;
    }

    /** 取父节点。子类判断自己是不是根节点时用得到。 */
    protected final PermissionComponent parent() {
        return parent;
    }

    /**
     * 从根到当前节点的路径。
     *
     * 做法是从自己开始一路往上走，把码塞进列表，最后整体反转。
     * 用 ArrayList 而不是递归，是因为这个动作本身就是一条链，
     * 递归写法反而要传一个累加参数，读起来更绕。
     */
    @Override
    public List<String> getPermissionPath() {
        List<String> path = new ArrayList<>();
        AbstractPermission current = this;
        while (current != null) {
            path.add(current.getPermCode());
            // 环在这里的表现是死循环而不是报错：父子关系一旦成环，往上走永远到不了 null，
            // 接口会挂在那里不返回。加个上限把它变成异常，至少能看出是哪条权限出了问题。
            if (path.size() > MAX_PATH_LENGTH) {
                throw new IllegalStateException("权限路径超过 " + MAX_PATH_LENGTH
                        + " 层，父子关系可能存在环形结构：" + getPermCode());
            }
            // parent 为 null 时强转是安全的：null 可以赋给任何引用类型，循环随即结束
            current = (AbstractPermission) current.parent;
        }
        Collections.reverse(path);
        return path;
    }
}
