package com.bank.digital_bank.transaction.dto;

import java.math.BigDecimal;

/**
 * 转账成功后的返回结果，包含双方余额和两条流水 ID。
 */
public record TransferResult(
        Long outTransactionId,
        Long inTransactionId,
        Long fromAccountId,
        Long toAccountId,
        BigDecimal amount,
        BigDecimal fromBalance,
        BigDecimal toBalance
) {
}
