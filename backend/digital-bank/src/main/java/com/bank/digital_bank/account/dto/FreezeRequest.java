package com.bank.digital_bank.account.dto;

import jakarta.validation.constraints.Size;

/**
 * 冻结账户请求体。
 * 冻结原因会写进 t_account.freeze_reason，并在账户详情里返回，便于事后追溯。
 */
public record FreezeRequest(
        @Size(max = 100, message = "冻结原因不能超过 100 个字符")
        String reason
) {
}
