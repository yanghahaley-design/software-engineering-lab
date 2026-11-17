package com.bank.digital_bank;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

/**
 * 启动测试：使用 H2 内存数据库，不需要本机 MySQL。
 */
@SpringBootTest
@ActiveProfiles("test")
class DigitalBankApplicationTests {

    @Test
    void contextLoads() {
    }
}
