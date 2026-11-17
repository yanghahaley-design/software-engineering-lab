package com.bank.digital_bank.transaction;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public interface TransactionRepository extends JpaRepository<Transaction, Long> {

    Page<Transaction> findByAccountId(Long accountId, Pageable pageable);

    /**
     * 统计某个时间点之后该账户的转出总额（转账转出 + 取款），用于单日累计风控。
     */
    @Query("select coalesce(sum(t.amount), 0) from Transaction t " +
            "where t.account.id = :accountId " +
            "and t.type in ('TRANSFER_OUT', 'WITHDRAW') " +
            "and t.createTime >= :startTime")
    BigDecimal sumOutAmountSince(@Param("accountId") Long accountId,
                                 @Param("startTime") LocalDateTime startTime);

    /**
     * 统计某个时间点之后该账户指定类型的流水笔数，用于“1 分钟内最多 5 笔”风控。
     */
    long countByAccountIdAndTypeAndCreateTimeAfter(Long accountId, String type, LocalDateTime time);
}
