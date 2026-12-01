package com.rbac.security.proxy;

import com.rbac.model.User;
import com.rbac.pattern.observer.EventSubject;
import com.rbac.security.PermissionMapping;
import com.rbac.security.audit.SecurityAuditEvent;
import com.rbac.security.exception.AuthenticationRequiredException;
import com.rbac.service.UserService;
import com.rbac.service.exception.PermissionDeniedException;
import com.rbac.service.exception.UserNotFoundException;
import com.rbac.service.support.Operator;
import com.rbac.service.support.OperatorContext;

import java.util.Objects;
import java.util.Set;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * 权限校验的公共实现，静态代理与动态代理都走这里。
 *
 * 关键约束：构造器里的 UserService 必须是真实业务对象，不能是权限代理。
 * 如果传的是代理，getUserPermissionCodes 又会触发一次权限检查，形成递归；
 * 如果它要求 user:read，还会变成“检查权限前先检查权限”。
 *
 * 校验顺序固定为：取身份 → 未登录直接拒绝 → 回库确认身份仍然有效 →
 * 查权限集合 → 判断 → 发布审计 → 放行/抛异常。
 * 审计在真实业务方法之前发布，拒绝的请求不会先执行业务再报错。
 *
 * 身份确认这一层刻意不做缓存。请求可能带着一个已经被禁用、甚至已经被删掉的用户 id
 * 进来，每次受保护调用都回库问一次；缓存一加，就又会出现“禁用之后还能用一会儿”的窗口。
 */
public final class PermissionCheckSupport {

    private static final Logger LOG = Logger.getLogger(PermissionCheckSupport.class.getName());

    /** 真实的用户服务，只用来查权限，不能是代理。 */
    private final UserService permissionQueryService;

    /** 实验四的事件主题，安全审计事件从这里进入监听器链。 */
    private final EventSubject eventSubject;

    /** 注入真实用户服务与事件主题。 */
    public PermissionCheckSupport(UserService permissionQueryService, EventSubject eventSubject) {
        this.permissionQueryService = Objects.requireNonNull(permissionQueryService,
                "权限查询服务不能为空，且必须是真实业务对象，不能是代理");
        this.eventSubject = Objects.requireNonNull(eventSubject, "事件主题不能为空");
    }

    /**
     * 按接口名与方法名校验。
     *
     * 公开方法（目前只有 login）直接返回；受保护方法没有映射会在 PermissionMapping
     * 里抛配置异常，不会静默放行。
     */
    public void check(String serviceName, String methodName) {
        String permissionCode = PermissionMapping.required(serviceName, methodName);
        if (permissionCode == null) {
            return;
        }
        checkPermission(serviceName + "." + methodName, permissionCode);
    }

    /** 按端点与权限码校验，动态代理读到的注解也走这里。 */
    public void checkPermission(String endpoint, String requiredPermission) {
        Operator operator = OperatorContext.current();
        if (operator == null || operator.getId() == null) {
            publish(endpoint, requiredPermission, SecurityAuditEvent.RESULT_UNAUTHENTICATED,
                    "未登录或身份缺失", null, "anonymous");
            throw new AuthenticationRequiredException("未登录或身份缺失，无法访问：" + endpoint);
        }

        Set<String> permissions;
        User current;
        try {
            current = permissionQueryService.findById(operator.getId());
        } catch (UserNotFoundException e) {
            // 上下文里的 id 在库里已经不存在了。删号之后旧会话不能继续用。
            publish(endpoint, requiredPermission, SecurityAuditEvent.RESULT_UNAUTHENTICATED,
                    "身份已失效：用户不存在", operator.getId(), operator.getName());
            throw new AuthenticationRequiredException("身份已失效，请重新登录：" + endpoint);
        } catch (RuntimeException e) {
            // 身份查询本身失败，和“查不到人”不是一回事，单记 CHECK_FAILED
            LOG.log(Level.WARNING, "身份校验失败，阻断访问：" + endpoint, e);
            publish(endpoint, requiredPermission, SecurityAuditEvent.RESULT_CHECK_FAILED,
                    "身份校验失败：" + e.getClass().getSimpleName(),
                    operator.getId(), operator.getName());
            throw new PermissionDeniedException("权限校验失败，请稍后重试");
        }
        if (!current.isEnabled()) {
            publish(endpoint, requiredPermission, SecurityAuditEvent.RESULT_UNAUTHENTICATED,
                    "身份已失效：账号已被禁用", operator.getId(), operator.getName());
            throw new AuthenticationRequiredException("账号已被禁用，无法访问：" + endpoint);
        }

        try {
            permissions = permissionQueryService.getUserPermissionCodes(operator.getId());
        } catch (RuntimeException e) {
            // 权限查询失败属于安全检查基础设施故障，不能记成 DENIED，也不能放行。
            // 发布一条 CHECK_FAILED：审计能区分“没有权限”和“权限服务坏了”。
            // 注意：如果故障就是数据库整体不可用，审计落库同样会失败，
            // 这时只能靠控制台监听器与这条 warning 日志兜底。
            LOG.log(Level.WARNING, "权限查询失败，阻断访问：" + endpoint, e);
            publish(endpoint, requiredPermission, SecurityAuditEvent.RESULT_CHECK_FAILED,
                    "权限查询失败：" + e.getClass().getSimpleName(),
                    operator.getId(), operator.getName());
            throw new PermissionDeniedException("权限校验失败，请稍后重试");
        }

        if (!permissions.contains(requiredPermission)) {
            publish(endpoint, requiredPermission, SecurityAuditEvent.RESULT_DENIED,
                    "缺少权限：" + requiredPermission, operator.getId(), operator.getName());
            throw new PermissionDeniedException("缺少权限：" + requiredPermission);
        }

        publish(endpoint, requiredPermission, SecurityAuditEvent.RESULT_ALLOWED,
                "校验通过", operator.getId(), operator.getName());
    }

    /** 发布安全审计事件。审计监听器异常由主题隔离，不会改变校验结果。 */
    private void publish(String endpoint, String requiredPermission, String result, String detail,
                         Long operatorId, String operatorName) {
        SecurityAuditEvent event = new SecurityAuditEvent(this, operatorId, operatorName,
                endpoint, requiredPermission, result, detail);
        eventSubject.notifyListeners(event);
    }
}
