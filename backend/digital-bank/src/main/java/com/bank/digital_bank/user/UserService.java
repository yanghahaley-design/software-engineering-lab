package com.bank.digital_bank.user;

import com.bank.digital_bank.common.BizException;
import com.bank.digital_bank.common.JwtUtil;
import com.bank.digital_bank.user.dto.LoginRequest;
import com.bank.digital_bank.user.dto.LoginResponse;
import com.bank.digital_bank.user.dto.RegisterRequest;
import com.bank.digital_bank.user.dto.UserVO;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 用户业务：注册、登录、查询当前用户。
 */
@Service
public class UserService {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtUtil jwtUtil;

    public UserService(UserRepository userRepository,
                       PasswordEncoder passwordEncoder,
                       JwtUtil jwtUtil) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtUtil = jwtUtil;
    }

    /** 密码强度规则：8-30 位，且同时包含字母和数字 */
    private static final java.util.regex.Pattern PASSWORD_PATTERN =
            java.util.regex.Pattern.compile("^(?=.*[A-Za-z])(?=.*\\d).{8,30}$");

    /**
     * 注册普通用户。密码使用 BCrypt 加密后再存库。
     * 密码强度在 DTO 上已经校验一次，这里再校验一次，保证直接调用 Service 时同样安全。
     */
    @Transactional
    public UserVO register(RegisterRequest request) {
        if (request.password() == null || !PASSWORD_PATTERN.matcher(request.password()).matches()) {
            throw new BizException("密码需 8-30 位，且同时包含字母和数字");
        }
        if (userRepository.existsByUsername(request.username())) {
            throw new BizException(409, "用户名已存在，请换一个");
        }

        User user = new User();
        user.setUsername(request.username());
        user.setPassword(passwordEncoder.encode(request.password()));
        user.setRealName(request.realName());
        user.setRole("USER");
        userRepository.save(user);

        return toVO(user);
    }

    /**
     * 登录：校验密码，成功后生成 JWT。
     */
    public LoginResponse login(LoginRequest request) {
        User user = userRepository.findByUsername(request.username())
                .orElseThrow(() -> new BizException(401, "用户名或密码错误"));

        if (!passwordEncoder.matches(request.password(), user.getPassword())) {
            throw new BizException(401, "用户名或密码错误");
        }

        String token = jwtUtil.generateToken(user.getId(), user.getUsername(), user.getRole());
        return new LoginResponse(token, toVO(user));
    }

    public User getById(Long userId) {
        return userRepository.findById(userId)
                .orElseThrow(() -> new BizException(404, "用户不存在"));
    }

    public static UserVO toVO(User user) {
        return new UserVO(user.getId(), user.getUsername(), user.getRealName(), user.getRole());
    }
}
