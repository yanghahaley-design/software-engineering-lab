package com.bank.digital_bank.common;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.SignatureAlgorithm;
import io.jsonwebtoken.security.Keys;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.Date;

/**
 * JWT 工具类：登录成功后生成 Token，请求到达时解析 Token。
 * Token 中保存用户 id、用户名和角色，服务端不需要保存 Session。
 *
 * <p>密钥来源优先级：环境变量 JWT_SECRET → application-(dev|demo).properties → 临时随机密钥。
 * 没配密钥时不再使用写死的弱字符串，而是启动时随机生成（重启后旧 Token 失效，只适合本地调试）。</p>
 */
@Slf4j
@Component
public class JwtUtil {

    /** HS256 要求密钥至少 32 字节 */
    private static final int MIN_SECRET_BYTES = 32;

    private final SecretKey key;
    private final long expireHours;

    public JwtUtil(@Value("${app.jwt.secret:}") String secret,
                   @Value("${app.jwt.expire-hours:24}") long expireHours) {
        this.key = buildKey(secret);
        this.expireHours = expireHours;
    }

    private static SecretKey buildKey(String secret) {
        if (secret == null || secret.isBlank()) {
            log.warn("未配置 app.jwt.secret（环境变量 JWT_SECRET），已生成临时随机密钥；"
                    + "重启后已签发的 Token 会全部失效，生产环境请显式配置密钥");
            byte[] random = new byte[MIN_SECRET_BYTES];
            new SecureRandom().nextBytes(random);
            return Keys.hmacShaKeyFor(random);
        }
        byte[] bytes = secret.getBytes(StandardCharsets.UTF_8);
        if (bytes.length < MIN_SECRET_BYTES) {
            throw new IllegalStateException(
                    "app.jwt.secret 至少需要 " + MIN_SECRET_BYTES + " 个字节（当前 " + bytes.length + "）");
        }
        return Keys.hmacShaKeyFor(bytes);
    }

    /**
     * 生成 Token。
     */
    public String generateToken(Long userId, String username, String role) {
        Date now = new Date();
        Date expireAt = new Date(now.getTime() + expireHours * 60 * 60 * 1000);
        return Jwts.builder()
                .setSubject(String.valueOf(userId))
                .claim("username", username)
                .claim("role", role)
                .setIssuedAt(now)
                .setExpiration(expireAt)
                .signWith(key, SignatureAlgorithm.HS256)
                .compact();
    }

    /**
     * 解析 Token；如果签名不对或已过期，会抛出 JwtException。
     */
    public Claims parseToken(String token) {
        return Jwts.parserBuilder()
                .setSigningKey(key)
                .build()
                .parseClaimsJws(token)
                .getBody();
    }
}
