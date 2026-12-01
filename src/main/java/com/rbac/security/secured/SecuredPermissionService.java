package com.rbac.security.secured;

import com.rbac.pattern.composite.PermissionComponent;
import com.rbac.pattern.composite.PermissionComponentSafe;
import com.rbac.security.PermissionCodes;
import com.rbac.security.annotation.RequiresPermission;
import com.rbac.service.PermissionService;

/**
 * 带权限声明的权限服务接口。
 *
 * 只重声明建树方法，因为实验五手册只要求把 PermissionService.buildPermissionTree
 * 纳入映射，并没有要求为权限 CRUD 再造一套静态代理。动态代理可以拿这个接口
 * 演示“任意业务接口都能生成代理”；如果调用未映射的方法，会按配置错误拒绝，
 * 不会悄悄放行。
 */
public interface SecuredPermissionService extends PermissionService {

    /** 建树是查看操作，需要 perm:read。 */
    @Override
    @RequiresPermission(PermissionCodes.PERM_READ)
    PermissionComponent buildPermissionTree();

    /** 安全式建树同样需要 perm:read。 */
    @Override
    @RequiresPermission(PermissionCodes.PERM_READ)
    PermissionComponentSafe buildPermissionTreeSafe();
}
