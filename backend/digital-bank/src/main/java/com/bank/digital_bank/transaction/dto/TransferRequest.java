package com.bank.digital_bank.transaction.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;

/**
 * 转账请求体。
 */
public record TransferRequest(
        @NotNull(message = "转出账户 ID 不能为空")
        Long fromAccountId,

        @NotNull(message = "转入账户 ID 不能为空")
        Long toAccountId,

        @NotNull(message = "转账金额不能为空")
        @DecimalMin(value = "0.01", message = "转账金额必须大于 0")
        BigDecimal amount
) {
}
