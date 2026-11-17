package com.bank.digital_bank.transaction.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;

/**
 * 存款/取款请求体。
 */
public record AmountRequest(
        @NotNull(message = "账户 ID 不能为空")
        Long accountId,

        @NotNull(message = "金额不能为空")
        @DecimalMin(value = "0.01", message = "金额必须大于 0")
        BigDecimal amount
) {
}
