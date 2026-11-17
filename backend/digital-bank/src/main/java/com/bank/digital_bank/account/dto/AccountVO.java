package com.bank.digital_bank.account.dto;

import java.math.BigDecimal;

/**
 * 账户信息，返回给前端时不暴露 User 实体。
 */
public record AccountVO(
        Long id,
        String accountNo,
        BigDecimal balance,
        Integer status,
        String statusText,
        Long userId,
        String ownerUsername
) {
}
