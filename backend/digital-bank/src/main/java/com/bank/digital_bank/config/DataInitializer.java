package com.bank.digital_bank.config;

import com.bank.digital_bank.account.Account;
import com.bank.digital_bank.account.AccountRepository;
import com.bank.digital_bank.user.User;
import com.bank.digital_bank.user.UserRepository;
import org.springframework.boot.CommandLineRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Profile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;

/**
 * 启动时写入演示账号，方便老师和同学直接登录测试。
 * 测试环境（test profile）不会执行本类。
 */
@Profile("!test")
@ConditionalOnProperty(prefix = "app.seed", name = "enabled", havingValue = "true", matchIfMissing = false)
@Component
public class DataInitializer implements CommandLineRunner {

    private final UserRepository userRepository;
    private final AccountRepository accountRepository;
    private final PasswordEncoder passwordEncoder;

    public DataInitializer(UserRepository userRepository,
                           AccountRepository accountRepository,
                           PasswordEncoder passwordEncoder) {
        this.userRepository = userRepository;
        this.accountRepository = accountRepository;
        this.passwordEncoder = passwordEncoder;
    }

    @Override
    public void run(String... args) {
        createUser("admin", "Admin@2026", "系统管理员", "ADMIN");
        User demo = createUser("demo", "Bank@2026", "演示用户", "USER");

        // 给 demo 用户一个初始余额为 10000 的账户，方便直接测试转账
        if (accountRepository.findByUserIdOrderByIdAsc(demo.getId()).isEmpty()) {
            Account account = new Account();
            account.setAccountNo("6222000000000001");
            account.setBalance(new BigDecimal("10000.00"));
            account.setStatus(0);
            account.setUser(demo);
            accountRepository.save(account);
        }
    }

    /**
     * 用户已存在时直接返回，不重复插入。
     */
    private User createUser(String username, String rawPassword, String realName, String role) {
        return userRepository.findByUsername(username).orElseGet(() -> {
            User user = new User();
            user.setUsername(username);
            user.setPassword(passwordEncoder.encode(rawPassword));
            user.setRealName(realName);
            user.setRole(role);
            return userRepository.save(user);
        });
    }
}
