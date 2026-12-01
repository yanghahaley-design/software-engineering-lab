package com.bank.digital_bank.transaction.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

/**
 * 存款/取款请求体。
 *
 * @param accountId 账户 ID
 * @param amount    金额，最多两位小数（数据库 DECIMAL(18,2) 的精度）
 * @param requestId 幂等键，前端每次提交生成一个 UUID；同一个用户重复提交同一 requestId 只会入账一次
 */
public record AmountRequest(
        @NotNull(message = "账户 ID 不能为空")
        Long accountId,

        @NotNull(message = "金额不能为空")
        @DecimalMin(value = "0.01", message = "金额必须大于 0")
        @Digits(integer = 16, fraction = 2, message = "金额最多保留两位小数，整数部分不超过 16 位")
        BigDecimal amount,

        @Size(max = 64, message = "requestId 长度不能超过 64 个字符")
        String requestId
) {
}
