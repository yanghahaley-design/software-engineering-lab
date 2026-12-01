package com.bank.digital_bank.user;

import com.bank.digital_bank.common.BizException;
import com.bank.digital_bank.user.dto.LoginRequest;
import com.bank.digital_bank.user.dto.LoginResponse;
import com.bank.digital_bank.user.dto.RegisterRequest;
import com.bank.digital_bank.user.dto.UserVO;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest
@ActiveProfiles("test")
@Transactional
class UserServiceTest {

    @Autowired
    private UserService userService;

    @Autowired
    private UserRepository userRepository;

    @Test
    void registerShouldEncryptPasswordAndLoginShouldReturnToken() {
        UserVO user = userService.register(new RegisterRequest("student01", "Student@2026", "张三"));

        assertNotNull(user.id());
        assertEquals("USER", user.role());

        User saved = userRepository.findByUsername("student01").orElseThrow();
        assertNotEquals("Student@2026", saved.getPassword());
        assertTrue(saved.getPassword().startsWith("$2"), "密码应该是 BCrypt 密文");

        LoginResponse login = userService.login(new LoginRequest("student01", "Student@2026"));
        assertNotNull(login.token());
        assertEquals("student01", login.user().username());
    }

    @Test
    void duplicateUsernameShouldFail() {
        userService.register(new RegisterRequest("student02", "Student@2026", "李四"));

        BizException exception = assertThrows(BizException.class,
                () -> userService.register(new RegisterRequest("student02", "Abcdefg1", "李四")));

        assertEquals(409, exception.getCode());
        assertTrue(exception.getMessage().contains("用户名已存在"));
    }

    @Test
    void wrongPasswordShouldFail() {
        userService.register(new RegisterRequest("student03", "Student@2026", "王五"));

        BizException exception = assertThrows(BizException.class,
                () -> userService.login(new LoginRequest("student03", "wrong-password")));

        assertEquals(401, exception.getCode());
    }
}
