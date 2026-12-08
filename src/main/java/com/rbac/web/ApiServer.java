package com.rbac.web;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonSyntaxException;
import com.rbac.dao.AuditLogDao;
import com.rbac.dao.PermissionDao;
import com.rbac.dao.RoleDao;
import com.rbac.dao.UserDao;
import com.rbac.demo.Assembly;
import com.rbac.event.listener.AuditLogListener;
import com.rbac.factory.DaoFactory;
import com.rbac.model.AuditLog;
import com.rbac.model.Role;
import com.rbac.model.RoleStatus;
import com.rbac.model.User;
import com.rbac.model.UserStatus;
import com.rbac.security.PermissionCodes;
import com.rbac.security.exception.AuthenticationRequiredException;
import com.rbac.security.proxy.PermissionCheckSupport;
import com.rbac.security.proxy.RolePermissionCheckProxy;
import com.rbac.security.proxy.UserPermissionCheckProxy;
import com.rbac.service.PermissionService;
import com.rbac.service.RoleService;
import com.rbac.service.UserService;
import com.rbac.service.exception.BusinessException;
import com.rbac.service.exception.PermissionDeniedException;
import com.rbac.service.exception.RoleNotFoundException;
import com.rbac.service.exception.UserNotFoundException;
import com.rbac.service.support.Operator;
import com.rbac.service.support.OperatorContext;
import com.sun.net.httpserver.Headers;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executors;

/**
 * 实验六用的轻量 REST 服务。
 *
 * 不引入 Spring：JDK 自带的 HttpServer 足够支撑课程演示，也不会把 Node/Maven 构建拖重。
 * 但“轻”不等于“省事”：鉴权、权限校验、DTO、CORS、错误分类都按真实后端的规矩做，
 * 前端把 VITE_USE_MOCK 切到 false 就能直接跑。
 *
 * 权限校验全部委托实验五的代理层，Web 层不重复实现 RBAC。
 */
public final class ApiServer {

    private static final DateTimeFormatter TIME_FORMAT =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    /** 审计分页/筛选在内存里做，最多扫最近 1000 条；课程数据量足够。 */
    private static final int AUDIT_SCAN_LIMIT = 1000;

    private final Assembly assembly;
    private final int port;
    private final HttpServer server;
    private final Gson gson = new GsonBuilder().serializeNulls().create();

    private final UserDao userDao;
    private final RoleDao roleDao;
    private final PermissionDao permissionDao;
    private final AuditLogDao auditLogDao;

    private final UserService realUser;
    private final RoleService realRole;
    private final UserService securedUser;
    private final RoleService securedRole;
    private final PermissionService realPermission;
    private final PermissionCheckSupport support;
    private final DtoMapper mapper;
    private final TokenService tokens;

    public ApiServer(Assembly assembly, int port) {
        this.assembly = assembly;
        this.port = port;

        DaoFactory factory = assembly.currentFactory();
        this.userDao = factory.createUserDao();
        this.roleDao = factory.createRoleDao();
        this.permissionDao = factory.createPermissionDao();
        this.auditLogDao = factory.createAuditLogDao();

        this.realUser = assembly.userService();
        this.realRole = assembly.roleService();
        this.realPermission = assembly.permissionService();
        this.support = new PermissionCheckSupport(realUser, assembly.eventSubject());
        this.securedUser = new UserPermissionCheckProxy(realUser, support);
        this.securedRole = new RolePermissionCheckProxy(realRole, support);
        this.mapper = new DtoMapper(userDao, roleDao, permissionDao);

        String secret = System.getProperty("rbac.jwt.secret", "rbac-lab6-dev-secret");
        // TTL 可配置：默认 8 小时。留出这个开关是为了能真实地测一次"过期"，
        // 而不是只测伪造签名——过期分支与签名分支走的是不同的代码路径。
        long ttlSeconds = Long.getLong("rbac.jwt.ttl", 8 * 3600L);
        this.tokens = new TokenService(secret, ttlSeconds);

        // 实验四的审计监听器在这里注册；登录、角色变更、安全校验都会落 audit_log
        assembly.eventSubject().registerListener(new AuditLogListener(auditLogDao));

        this.server = createServer();
    }

    private HttpServer createServer() {
        try {
            HttpServer http = HttpServer.create(new InetSocketAddress("127.0.0.1", port), 0);
            http.setExecutor(Executors.newFixedThreadPool(8));
            http.createContext("/api", this::handle);
            return http;
        } catch (IOException e) {
            throw new IllegalStateException("启动 HTTP 服务失败，端口 " + port, e);
        }
    }

    public void start() {
        server.start();
    }

    public void stop() {
        server.stop(0);
    }

    /* ======================= 请求入口 ======================= */

    private void handle(HttpExchange exchange) {
        try {
            applyCors(exchange);
            if ("OPTIONS".equalsIgnoreCase(exchange.getRequestMethod())) {
                exchange.sendResponseHeaders(204, -1);
                return;
            }

            String path = exchange.getRequestURI().getPath();
            if ("/api/auth/login".equals(path) && "POST".equalsIgnoreCase(exchange.getRequestMethod())) {
                login(exchange);
                return;
            }

            TokenService.Principal principal = authenticate(exchange);
            OperatorContext.set(new Operator(principal.id(), principal.name()));
            try {
                route(exchange, path);
            } finally {
                OperatorContext.clear();
            }
        } catch (ApiException e) {
            sendError(exchange, e.status, e.getMessage());
        } catch (AuthenticationRequiredException e) {
            sendError(exchange, 403, e.getMessage());
        } catch (PermissionDeniedException e) {
            sendError(exchange, 403, e.getMessage());
        } catch (UserNotFoundException | RoleNotFoundException e) {
            sendError(exchange, 404, e.getMessage());
        } catch (BusinessException e) {
            sendError(exchange, 400, e.getMessage());
        } catch (JsonSyntaxException | IllegalArgumentException e) {
            sendError(exchange, 400, "请求参数不合法：" + e.getMessage());
        } catch (Exception e) {
            e.printStackTrace();
            sendError(exchange, 500, "服务器内部错误");
        } finally {
            try {
                exchange.close();
            } catch (Exception ignored) {
                // 响应已写出时关闭会抛异常，忽略即可
            }
        }
    }

    private void route(HttpExchange exchange, String path) throws IOException {
        String method = exchange.getRequestMethod().toUpperCase();
        Map<String, String> query = query(exchange);

        if ("/api/auth/logout".equals(path) && "POST".equals(method)) {
            String header = exchange.getRequestHeaders().getFirst("Authorization");
            if (header != null && header.startsWith("Bearer ")) {
                tokens.revoke(header.substring("Bearer ".length()).trim());
            }
            sendOk(exchange, null, "已退出登录");
            return;
        }
        if ("/api/auth/profile".equals(path) && "GET".equals(method)) {
            profile(exchange);
            return;
        }

        if ("/api/users".equals(path)) {
            switch (method) {
                case "GET" -> listUsers(exchange, query);
                case "POST" -> createUser(exchange);
                case "PUT" -> updateUser(exchange);
                case "DELETE" -> deleteUser(exchange, query);
                default -> throw new ApiException(405, "不支持的方法");
            }
            return;
        }
        if ("/api/users/roles".equals(path) && "PUT".equals(method)) {
            assignUserRoles(exchange);
            return;
        }

        if ("/api/roles".equals(path)) {
            switch (method) {
                case "GET" -> listRoles(exchange, query);
                case "POST" -> createRole(exchange);
                case "PUT" -> updateRole(exchange);
                case "DELETE" -> deleteRole(exchange, query);
                default -> throw new ApiException(405, "不支持的方法");
            }
            return;
        }
        if ("/api/roles/permissions".equals(path) && "PUT".equals(method)) {
            assignRolePermissions(exchange);
            return;
        }

        if ("/api/permissions/tree".equals(path) && "GET".equals(method)) {
            permissionTree(exchange);
            return;
        }

        if ("/api/audit/logs".equals(path) && "GET".equals(method)) {
            auditLogs(exchange, query);
            return;
        }
        if ("/api/audit/statistics".equals(path) && "GET".equals(method)) {
            auditStatistics(exchange);
            return;
        }
        if (path.startsWith("/api/audit/logs/") && "GET".equals(method)) {
            auditDetail(exchange, path);
            return;
        }

        throw new ApiException(404, "接口不存在：" + method + " " + path);
    }

    /* ======================= 认证 ======================= */

    private TokenService.Principal authenticate(HttpExchange exchange) {
        String header = exchange.getRequestHeaders().getFirst("Authorization");
        if (header == null || !header.startsWith("Bearer ")) {
            throw new ApiException(401, "登录已过期，请重新登录");
        }
        TokenService.Principal principal = tokens.verify(header.substring("Bearer ".length()).trim());
        if (principal == null) {
            throw new ApiException(401, "登录已过期，请重新登录");
        }
        return principal;
    }

    private void login(HttpExchange exchange) throws IOException {
        JsonObject body = readJson(exchange);
        String username = text(body, "username");
        String password = text(body, "password");
        if (isBlank(username) || isBlank(password)) {
            throw new ApiException(400, "用户名和密码不能为空");
        }
        // 登录事件需要记录“谁在尝试登录”，此时还没有用户 id，只放名称
        OperatorContext.set(new Operator(null, username));
        try {
            User user = realUser.login(username, password);
            OperatorContext.set(new Operator(user.getId(), user.getUsername()));
            List<String> permissions = new ArrayList<>(
                    realUser.getUserPermissionCodes(user.getId()));
            Dtos.LoginResult result = new Dtos.LoginResult(tokens.issue(user),
                    mapper.toUser(user), permissions);
            sendOk(exchange, result, "ok");
        } finally {
            OperatorContext.clear();
        }
    }

    private void profile(HttpExchange exchange) throws IOException {
        Operator operator = OperatorContext.current();
        User user = realUser.findById(operator.getId());
        if (!user.isEnabled()) {
            throw new ApiException(401, "账号已被禁用，请重新登录");
        }
        List<String> permissions = new ArrayList<>(
                realUser.getUserPermissionCodes(user.getId()));
        sendOk(exchange, new Dtos.ProfileResult(mapper.toUser(user), permissions), "ok");
    }

    /* ======================= 用户 ======================= */

    private void listUsers(HttpExchange exchange, Map<String, String> query) throws IOException {
        int page = page(query);
        int size = size(query);
        String keyword = query.getOrDefault("keyword", "");
        List<User> users = securedUser.findUsersByCondition(keyword, page, size);
        long total = securedUser.countUsersByCondition(keyword);
        List<Dtos.UserDto> list = new ArrayList<>();
        for (User user : users) {
            list.add(mapper.toUser(user));
        }
        sendOk(exchange, new Dtos.PageResult(list, total, page, size), "ok");
    }

    private void createUser(HttpExchange exchange) throws IOException {
        JsonObject body = readJson(exchange);
        String username = require(body, "username");
        String password = require(body, "password");
        String email = require(body, "email");
        User draft = User.forRegistration(username, password, email);
        if ("DISABLED".equalsIgnoreCase(text(body, "status"))) {
            draft.setStatus(UserStatus.DISABLED);
        }
        User created = securedUser.register(draft);
        List<Long> roleIds = longList(body, "roleIds");
        if (!roleIds.isEmpty()) {
            securedUser.assignRolesToUser(created.getId(), roleIds);
        }
        sendOk(exchange, mapper.toUser(realUser.findById(created.getId())), "用户创建成功");
    }

    private void updateUser(HttpExchange exchange) throws IOException {
        JsonObject body = readJson(exchange);
        long id = requireLong(body, "id");
        User user = realUser.findById(id);
        String username = text(body, "username");
        String email = text(body, "email");
        if (!isBlank(username)) {
            user.setUsername(username);
        }
        if (!isBlank(email)) {
            user.setEmail(email);
        }
        if (body.has("status")) {
            user.setStatus(userStatus(text(body, "status")));
        }
        String password = text(body, "password");
        if (!isBlank(password)) {
            user.setPlainPassword(password);
        }
        securedUser.updateUser(user);
        if (body.has("roleIds")) {
            securedUser.assignRolesToUser(id, longList(body, "roleIds"));
        }
        sendOk(exchange, mapper.toUser(realUser.findById(id)), "用户更新成功");
    }

    private void deleteUser(HttpExchange exchange, Map<String, String> query) throws IOException {
        long id = parseLong(query.get("id"), "用户主键");
        securedUser.deleteUser(id);
        sendOk(exchange, null, "用户已删除");
    }

    private void assignUserRoles(HttpExchange exchange) throws IOException {
        JsonObject body = readJson(exchange);
        long userId = requireLong(body, "userId");
        securedUser.assignRolesToUser(userId, longList(body, "roleIds"));
        sendOk(exchange, mapper.toUser(realUser.findById(userId)), "角色分配成功");
    }

    /* ======================= 角色 ======================= */

    private void listRoles(HttpExchange exchange, Map<String, String> query) throws IOException {
        int page = page(query);
        int size = size(query);
        String keyword = query.getOrDefault("keyword", "");
        List<Role> roles = securedRole.findRolesByCondition(keyword, page, size);
        long total = securedRole.countRolesByCondition(keyword);
        sendOk(exchange, new Dtos.PageResult(mapper.toRoles(roles), total, page, size), "ok");
    }

    private void createRole(HttpExchange exchange) throws IOException {
        JsonObject body = readJson(exchange);
        Role role = new Role(require(body, "roleName"), text(body, "roleCode"),
                text(body, "description"));
        Role created = securedRole.createRole(role);
        sendOk(exchange, mapper.toRole(created, Map.of()), "角色创建成功");
    }

    private void updateRole(HttpExchange exchange) throws IOException {
        JsonObject body = readJson(exchange);
        long id = requireLong(body, "id");
        Role role = realRole.findById(id);
        String name = text(body, "roleName");
        String code = text(body, "roleCode");
        if (!isBlank(name)) {
            role.setRoleName(name);
        }
        if (!isBlank(code)) {
            role.setRoleCode(code);
        }
        if (body.has("description")) {
            role.setDescription(text(body, "description"));
        }
        if (body.has("status")) {
            role.setStatus(roleStatus(text(body, "status")));
        }
        securedRole.updateRole(role);
        sendOk(exchange, mapper.toRole(realRole.findById(id), Map.of()), "角色更新成功");
    }

    private void deleteRole(HttpExchange exchange, Map<String, String> query) throws IOException {
        long id = parseLong(query.get("id"), "角色主键");
        // 先做权限校验，再检查关联用户；否则无权限调用会先收到 400，泄露角色的关联信息
        support.check("RoleService", "deleteRole");
        long users = usersOfRole(id);
        if (users > 0) {
            throw new ApiException(400, "该角色当前关联 " + users + " 个用户，删除前需先处理关联用户");
        }
        realRole.deleteRole(id);
        sendOk(exchange, null, "角色已删除");
    }

    private long usersOfRole(long roleId) {
        long count = 0;
        for (User user : userDao.findAll()) {
            for (Role role : userDao.findRolesByUserId(user.getId())) {
                if (role.getId() != null && role.getId() == roleId) {
                    count++;
                    break;
                }
            }
        }
        return count;
    }

    private void assignRolePermissions(HttpExchange exchange) throws IOException {
        JsonObject body = readJson(exchange);
        long roleId = requireLong(body, "roleId");
        securedRole.assignPermissionsToRole(roleId, longList(body, "permissionIds"));
        sendOk(exchange, mapper.toRole(realRole.findById(roleId), Map.of()), "权限分配成功");
    }

    /* ======================= 权限 ======================= */

    private void permissionTree(HttpExchange exchange) throws IOException {
        support.checkPermission("PermissionService.tree", PermissionCodes.PERM_READ);
        sendOk(exchange, mapper.permissionTree(), "ok");
    }

    /* ======================= 审计 ======================= */

    private void auditLogs(HttpExchange exchange, Map<String, String> query) throws IOException {
        support.checkPermission("AuditLog.list", PermissionCodes.AUDIT_READ);
        int page = page(query);
        int size = size(query);

        List<AuditLog> filtered = new ArrayList<>();
        LocalDateTime from = timeBoundary(query.get("startTime"));
        LocalDateTime to = timeBoundary(query.get("endTime"));
        if (from == null && to == null) {
            from = rangeStart(query.get("range"));
        }
        String operator = query.getOrDefault("operator", "").trim().toLowerCase();
        String eventType = query.getOrDefault("eventType", "").trim();
        String result = query.getOrDefault("result", "").trim();

        for (AuditLog log : auditLogs()) {
            if (!operator.isEmpty()) {
                String name = log.getOperatorName() == null ? "" : log.getOperatorName().toLowerCase();
                if (!name.contains(operator)) {
                    continue;
                }
            }
            if (!eventType.isEmpty() && !eventType.equals(log.getEventType())) {
                continue;
            }
            if (!result.isEmpty() && !result.equals(DtoMapper.auditResult(log))) {
                continue;
            }
            LocalDateTime time = log.getEventTime();
            if (from != null && (time == null || time.isBefore(from))) {
                continue;
            }
            if (to != null && (time == null || time.isAfter(to))) {
                continue;
            }
            filtered.add(log);
        }

        filtered.sort(Comparator.comparing(AuditLog::getEventTime,
                Comparator.nullsLast(Comparator.reverseOrder())));

        int total = filtered.size();
        int fromIndex = Math.min((page - 1) * size, total);
        int toIndex = Math.min(fromIndex + size, total);
        List<AuditLog> pageRows = filtered.subList(fromIndex, toIndex);
        sendOk(exchange, new Dtos.PageResult(mapper.toAudits(pageRows), total, page, size), "ok");
    }

    private void auditStatistics(HttpExchange exchange) throws IOException {
        support.checkPermission("AuditLog.statistics", PermissionCodes.AUDIT_READ);
        long success = 0;
        long failed = 0;
        List<AuditLog> logs = auditLogs();
        for (AuditLog log : logs) {
            if ("FAILED".equals(DtoMapper.auditResult(log))) {
                failed++;
            } else {
                success++;
            }
        }
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("total", logs.size());
        data.put("success", success);
        data.put("failed", failed);
        sendOk(exchange, data, "ok");
    }

    private void auditDetail(HttpExchange exchange, String path) throws IOException {
        support.checkPermission("AuditLog.detail", PermissionCodes.AUDIT_READ);
        String raw = path.substring("/api/audit/logs/".length());
        long id = parseLong(raw, "日志主键");
        AuditLog log = auditLogDao.findById(id);
        if (log == null) {
            throw new ApiException(404, "日志不存在：" + id);
        }
        sendOk(exchange, mapper.toAudit(log), "ok");
    }

    private List<AuditLog> auditLogs() {
        return auditLogDao.findRecent(AUDIT_SCAN_LIMIT);
    }

    private LocalDateTime rangeStart(String range) {
        if (range == null || range.isBlank() || "CUSTOM".equalsIgnoreCase(range)) {
            return null;
        }
        LocalDateTime now = LocalDateTime.now();
        return switch (range.toUpperCase()) {
            case "24H" -> now.minusHours(24);
            case "7D" -> now.minusDays(7);
            case "30D" -> now.minusDays(30);
            default -> null;
        };
    }

    private LocalDateTime timeBoundary(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String normalized = value.trim().replace('T', ' ');
        if (normalized.length() == 16) {
            normalized = normalized + ":00";
        }
        try {
            return LocalDateTime.parse(normalized, TIME_FORMAT);
        } catch (RuntimeException e) {
            throw new ApiException(400, "时间格式应为 yyyy-MM-dd HH:mm:ss：" + value);
        }
    }

    /* ======================= HTTP 工具 ======================= */

    private void applyCors(HttpExchange exchange) {
        Headers headers = exchange.getResponseHeaders();
        headers.set("Access-Control-Allow-Origin", "*");
        headers.set("Access-Control-Allow-Headers", "Content-Type, Authorization");
        headers.set("Access-Control-Allow-Methods", "GET, POST, PUT, DELETE, OPTIONS");
        headers.set("Access-Control-Max-Age", "86400");
    }

    private void sendOk(HttpExchange exchange, Object data, String message) throws IOException {
        send(exchange, 200, new Dtos.ApiResponse(true, data, message));
    }

    private void sendError(HttpExchange exchange, int status, String message) {
        try {
            send(exchange, status, new Dtos.ApiResponse(false, null, message));
        } catch (IOException ignored) {
            // 连接已断开时无法再写响应
        }
    }

    private void send(HttpExchange exchange, int status, Object body) throws IOException {
        byte[] bytes = gson.toJson(body).getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json; charset=utf-8");
        exchange.sendResponseHeaders(status, bytes.length);
        try (OutputStream output = exchange.getResponseBody()) {
            output.write(bytes);
        }
    }

    private JsonObject readJson(HttpExchange exchange) throws IOException {
        String raw = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8).trim();
        if (raw.isEmpty()) {
            return new JsonObject();
        }
        return JsonParser.parseString(raw).getAsJsonObject();
    }

    private Map<String, String> query(HttpExchange exchange) {
        Map<String, String> values = new LinkedHashMap<>();
        String raw = exchange.getRequestURI().getRawQuery();
        if (raw == null || raw.isBlank()) {
            return values;
        }
        for (String pair : raw.split("&")) {
            int index = pair.indexOf('=');
            String key = index >= 0 ? pair.substring(0, index) : pair;
            String value = index >= 0 ? pair.substring(index + 1) : "";
            values.put(URLDecoder.decode(key, StandardCharsets.UTF_8),
                    URLDecoder.decode(value, StandardCharsets.UTF_8));
        }
        return values;
    }

    private int page(Map<String, String> query) {
        return Math.max(1, intValue(query.get("page"), 1));
    }

    private int size(Map<String, String> query) {
        return Math.min(100, Math.max(1, intValue(query.get("size"), 10)));
    }

    private int intValue(String raw, int fallback) {
        try {
            return raw == null ? fallback : Integer.parseInt(raw);
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    private String text(JsonObject body, String key) {
        if (!body.has(key) || body.get(key).isJsonNull()) {
            return null;
        }
        return body.get(key).getAsString();
    }

    private String require(JsonObject body, String key) {
        String value = text(body, key);
        if (isBlank(value)) {
            throw new ApiException(400, "缺少参数：" + key);
        }
        return value;
    }

    private long requireLong(JsonObject body, String key) {
        if (!body.has(key) || body.get(key).isJsonNull()) {
            throw new ApiException(400, "缺少参数：" + key);
        }
        return body.get(key).getAsLong();
    }

    private List<Long> longList(JsonObject body, String key) {
        List<Long> values = new ArrayList<>();
        if (!body.has(key) || body.get(key).isJsonNull()) {
            return values;
        }
        JsonArray array = body.getAsJsonArray(key);
        for (int i = 0; i < array.size(); i++) {
            values.add(array.get(i).getAsLong());
        }
        return values;
    }

    private long parseLong(String raw, String label) {
        if (isBlank(raw)) {
            throw new ApiException(400, "缺少参数：" + label);
        }
        try {
            return Long.parseLong(raw.trim());
        } catch (NumberFormatException e) {
            throw new ApiException(400, label + " 不是合法数字：" + raw);
        }
    }

    private static boolean isBlank(String value) {
        return value == null || value.trim().isEmpty();
    }

    private UserStatus userStatus(String value) {
        return "DISABLED".equalsIgnoreCase(value) ? UserStatus.DISABLED : UserStatus.ENABLED;
    }

    private RoleStatus roleStatus(String value) {
        return "DISABLED".equalsIgnoreCase(value) ? RoleStatus.DISABLED : RoleStatus.ENABLED;
    }

    /** 业务异常到 HTTP 状态的映射，供 handler 捕获。 */
    private static final class ApiException extends RuntimeException {
        private final int status;

        private ApiException(int status, String message) {
            super(message);
            this.status = status;
        }
    }
}
