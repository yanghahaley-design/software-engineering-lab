package com.bank.digital_bank.transaction;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

/**
 * 幂等记录，对应数据库 t_idempotency。
 *
 * <p>前端每次提交资金类请求时带一个 requestId（UUID），后端第一次处理成功后把结果序列化存下来；
 * 网络重试、用户连点导致同一 requestId 再次到达时，直接回放上次的结果，不会重复入账。</p>
 *
 * <p>idem_key 由「用户 ID + ':' + requestId」组成并加唯一约束：
 * 同一个 requestId 只会有一条记录，两个并发请求中后提交的那个会撞唯一键，
 * 于是整个事务回滚并返回 409，保证「至多入账一次」。</p>
 */
@Getter
@Setter
@Entity
@Table(name = "t_idempotency",
        uniqueConstraints = @UniqueConstraint(name = "uk_idempotency_key", columnNames = "idem_key"))
public class IdempotencyRecord {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** 幂等键：userId + ":" + requestId */
    @Column(name = "idem_key", nullable = false, length = 120)
    private String idemKey;

    /** 接口标识，例如 deposit / withdraw / transfer */
    @Column(nullable = false, length = 40)
    private String api;

    /** 首次成功处理的响应体 JSON，重复请求直接回放 */
    @Column(name = "response_json", nullable = false, length = 2000)
    private String responseJson;

    @Column(name = "create_time", nullable = false, updatable = false)
    private LocalDateTime createTime;

    @PrePersist
    public void prePersist() {
        if (createTime == null) {
            createTime = LocalDateTime.now();
        }
    }
}
