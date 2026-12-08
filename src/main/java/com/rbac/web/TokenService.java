package com.rbac.web;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.rbac.model.User;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.Base64;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 轻量 JWT（HS256），只用于课程演示。
 *
 * 三段式：header.payload.signature，payload 里放 userId、用户名与过期时间。
 * 没有引入 JWT 库，是为了让签名与校验过程在代码里可见；生产环境应换成成熟库，
 * 并把密钥从代码里移到环境变量或密钥管理服务。
 */
public final class TokenService {

    private static final Gson GSON = new Gson();
    private static final Base64.Encoder ENCODER = Base64.getUrlEncoder().withoutPadding();
    private static final Base64.Decoder DECODER = Base64.getUrlDecoder();

    private final byte[] secret;
    private final long ttlSeconds;
    /** 已登出的 token。内存实现，进程重启即清空；生产环境应换成集中式黑名单。 */
    private final Set<String> revoked = ConcurrentHashMap.newKeySet();

    public TokenService(String secret, long ttlSeconds) {
        this.secret = secret.getBytes(StandardCharsets.UTF_8);
        this.ttlSeconds = ttlSeconds;
    }

    /** 为登录成功的用户签发 token。 */
    public String issue(User user) {
        JsonObject header = new JsonObject();
        header.addProperty("alg", "HS256");
        header.addProperty("typ", "JWT");

        JsonObject payload = new JsonObject();
        payload.addProperty("sub", user.getId());
        payload.addProperty("name", user.getUsername());
        long now = Instant.now().getEpochSecond();
        payload.addProperty("iat", now);
        payload.addProperty("exp", now + ttlSeconds);

        String head = encode(header);
        String body = encode(payload);
        String signature = sign(head + "." + body);
        return head + "." + body + "." + signature;
    }

    /** 校验 token，失败返回 null。签名、格式、过期时间任一不满足都不放行。 */
    public Principal verify(String token) {
        if (token == null || token.isBlank() || revoked.contains(token)) {
            return null;
        }
        String[] parts = token.split("\\.");
        if (parts.length != 3) {
            return null;
        }
        String expected = sign(parts[0] + "." + parts[1]);
        if (!MessageDigest.isEqual(expected.getBytes(StandardCharsets.UTF_8),
                parts[2].getBytes(StandardCharsets.UTF_8))) {
            return null;
        }
        try {
            JsonObject payload = GSON.fromJson(
                    new String(DECODER.decode(parts[1]), StandardCharsets.UTF_8), JsonObject.class);
            long exp = payload.get("exp").getAsLong();
            if (Instant.now().getEpochSecond() >= exp) {
                return null;
            }
            return new Principal(payload.get("sub").getAsLong(), payload.get("name").getAsString());
        } catch (RuntimeException e) {
            return null;
        }
    }

    /** 登出：把当前 token 放进黑名单，直到进程结束。 */
    public void revoke(String token) {
        if (token != null && !token.isBlank()) {
            revoked.add(token);
        }
    }

    private String encode(JsonObject json) {
        return ENCODER.encodeToString(GSON.toJson(json).getBytes(StandardCharsets.UTF_8));
    }

    private String sign(String data) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret, "HmacSHA256"));
            return ENCODER.encodeToString(mac.doFinal(data.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalStateException("JWT 签名失败", e);
        }
    }

    /** token 中携带的身份。 */
    public record Principal(long id, String name) {
    }
}
