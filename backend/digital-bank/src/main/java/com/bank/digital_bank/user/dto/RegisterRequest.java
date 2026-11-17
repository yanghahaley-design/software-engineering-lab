package com.bank.digital_bank.user.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * 注册请求体。
 */
public record RegisterRequest(
        @NotBlank(message = "用户名不能为空")
        @Size(min = 3, max = 20, message = "用户名长度需为 3-20 个字符")
        String username,

        @NotBlank(message = "密码不能为空")
        @Size(min = 6, max = 30, message = "密码长度需为 6-30 个字符")
        String password,

        @NotBlank(message = "真实姓名不能为空")
        @Size(max = 20, message = "真实姓名不能超过 20 个字符")
        String realName
) {
}
