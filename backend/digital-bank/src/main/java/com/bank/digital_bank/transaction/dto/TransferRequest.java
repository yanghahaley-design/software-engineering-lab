package com.bank.digital_bank.transaction.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

/**
 * 转账请求体。
 * 收款人可以按账号（toAccountNo，推荐）或按账户 ID（toAccountId，兼容旧调用）指定，两者至少填一个。
 *
 * @param fromAccountId 转出账户 ID
 * @param toAccountId   转入账户 ID，与 toAccountNo 二选一
 * @param toAccountNo   转入账户的银行账号，例如 6222000000000002
 * @param amount        转账金额，最多两位小数
 * @param requestId     幂等键，前端每次提交生成一个 UUID
 * @param remark        用户自定义备注，最长 100 字
 */
public record TransferRequest(
        @NotNull(message = "转出账户 ID 不能为空")
        Long fromAccountId,

        Long toAccountId,

        @Size(min = 16, max = 32, message = "收款账号长度需为 16-32 个字符")
        String toAccountNo,

        @NotNull(message = "转账金额不能为空")
        @DecimalMin(value = "0.01", message = "转账金额必须大于 0")
        @Digits(integer = 16, fraction = 2, message = "转账金额最多保留两位小数，整数部分不超过 16 位")
        BigDecimal amount,

        @Size(max = 64, message = "requestId 长度不能超过 64 个字符")
        String requestId,

        @Size(max = 100, message = "备注不能超过 100 个字符")
        String remark
) {
}
