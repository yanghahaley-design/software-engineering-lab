package com.bank.digital_bank.user;

import com.bank.digital_bank.common.Result;
import com.bank.digital_bank.user.dto.LoginRequest;
import com.bank.digital_bank.user.dto.LoginResponse;
import com.bank.digital_bank.user.dto.RegisterRequest;
import com.bank.digital_bank.user.dto.UserVO;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 用户接口：注册、登录、查询当前登录用户。
 */
@RestController
@RequestMapping("/api")
public class UserController {

    private final UserService userService;

    public UserController(UserService userService) {
        this.userService = userService;
    }

    @PostMapping("/auth/register")
    public Result<UserVO> register(@Valid @RequestBody RegisterRequest request) {
        return Result.success("注册成功", userService.register(request));
    }

    @PostMapping("/auth/login")
    public Result<LoginResponse> login(@Valid @RequestBody LoginRequest request) {
        return Result.success("登录成功", userService.login(request));
    }

    /**
     * userId 由 AuthInterceptor 解析 Token 后放进 request。
     */
    @GetMapping("/users/me")
    public Result<UserVO> me(@RequestAttribute("userId") Long userId) {
        return Result.success(UserService.toVO(userService.getById(userId)));
    }
}
