package com.bank.digital_bank.transaction.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 交易流水展示对象。
 */
public record TransactionVO(
        Long id,
        Long accountId,
        String type,
        BigDecimal amount,
        String remark,
        LocalDateTime createTime
) {
}
