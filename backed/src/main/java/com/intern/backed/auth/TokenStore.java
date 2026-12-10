package com.intern.backed.auth;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.Date;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * JWT 令牌服务：无状态签发 + 验签，登出走内存黑名单。
 * 黑名单只在单实例内有效，多实例部署需换 Redis（学习项目不做）。
 */
@Slf4j
@Component
public class TokenStore {
    private final UserRepository userRepository;
    private final SecretKey key;
    private final long ttlMillis;
    private final Map<String, Long> revoked = new ConcurrentHashMap<>();

    public TokenStore(UserRepository userRepository,
                      @Value("${rag.jwt.secret:}") String secret,
                      @Value("${rag.jwt.ttl-minutes:720}") long ttlMinutes) {
        this.userRepository = userRepository;
        this.ttlMillis = ttlMinutes * 60_000L;
        if (secret == null || secret.isBlank()) {
            byte[] random = new byte[32];
            new SecureRandom().nextBytes(random);
            this.key = Keys.hmacShaKeyFor(random);
            log.warn("未配置 JWT_SECRET，已生成随机密钥；重启后所有令牌失效，生产环境请在 .env 中固定该值");
        } else {
            this.key = Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
        }
    }

    public String issue(User user) {
        long now = System.currentTimeMillis();
        return Jwts.builder()
                .subject(user.username())
                .claim("uid", user.id())
                .claim("role", user.role())
                .issuedAt(new Date(now))
                .expiration(new Date(now + ttlMillis))
                .signWith(key)
                .compact();
    }

    /** 验签通过后再查库，保证角色变更/账号删除立即生效；失败一律返回 null 交由拦截器抛 401 */
    public User resolve(String token) {
        if (token == null || token.isBlank()) {
            return null;
        }
        pruneRevoked();
        if (revoked.containsKey(token)) {
            return null;
        }
        try {
            Claims claims = Jwts.parser().verifyWith(key).build()
                    .parseSignedClaims(token).getPayload();
            return userRepository.findByUsername(claims.getSubject()).orElse(null);
        } catch (JwtException | IllegalArgumentException e) {
            log.debug("JWT 校验失败: {}", e.getMessage());
            return null;
        }
    }

    public void remove(String token) {
        if (token == null || token.isBlank()) {
            return;
        }
        try {
            Date exp = Jwts.parser().verifyWith(key).build()
                    .parseSignedClaims(token).getPayload().getExpiration();
            revoked.put(token, exp.getTime());
        } catch (JwtException | IllegalArgumentException e) {
            revoked.put(token, System.currentTimeMillis() + ttlMillis);
        }
    }

    private void pruneRevoked() {
        long now = System.currentTimeMillis();
        revoked.entrySet().removeIf(e -> e.getValue() < now);
    }
}