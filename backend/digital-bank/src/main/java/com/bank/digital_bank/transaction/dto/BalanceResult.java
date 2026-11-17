package com.bank.digital_bank.transaction.dto;

import java.math.BigDecimal;

/**
 * 存款/取款成功后的返回结果。
 */
public record BalanceResult(
        Long transactionId,
        Long accountId,
        BigDecimal amount,
        BigDecimal balance
) {
}
