package com.bank.digital_bank.account.dto;

import java.math.BigDecimal;

/**
 * 账户信息，返回给前端时不暴露 User 实体。
 *
 * @param freezeReason 冻结原因，正常状态为 null
 */
public record AccountVO(
        Long id,
        String accountNo,
        BigDecimal balance,
        Integer status,
        String statusText,
        Long userId,
        String ownerUsername,
        String freezeReason
) {
}
