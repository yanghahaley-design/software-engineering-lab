package com.bank.digital_bank.user.dto;

/**
 * 返回给前端的用户信息，不包含密码。
 */
public record UserVO(Long id, String username, String realName, String role) {
}
