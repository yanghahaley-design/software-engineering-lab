package com.bank.digital_bank.user.dto;

/**
 * 登录成功后的返回结果：Token + 用户基本信息。
 */
public record LoginResponse(String token, UserVO user) {
}
