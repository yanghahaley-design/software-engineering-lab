package com.bank.digital_bank.transaction;

import com.bank.digital_bank.account.AccountService;
import com.bank.digital_bank.user.UserService;
import com.bank.digital_bank.user.dto.RegisterRequest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 并发不超扣测试（对应需求规格说明书“并发情况下不得出现超扣、单边账”）。
 *
 * <p>本类刻意不加 @Transactional：只有每个线程用自己的事务提交，
 * 才能真正观察悲观锁（SELECT ... FOR UPDATE）的效果。为了让这些已提交的数据
 * 不影响其它测试类，这里使用独立的内存数据库 digital_bank_concurrency。</p>
 *
 * <p>场景：账户余额 10000，25 个线程各取 500。</p>
 * <ul>
 *   <li>只可能有 20 次成功，其余因余额不足被拒绝；</li>
 *   <li>最终余额必须严格等于 10000 - 成功次数 × 500，不能出现负数或丢钱；</li>
 *   <li>账实相符：余额 + 成功取款总额 = 初始余额。</li>
 * </ul>
 */
@SpringBootTest
@ActiveProfiles("test")
@TestPropertySource(properties = {
        "spring.datasource.url=jdbc:h2:mem:digital_bank_concurrency;MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1;LOCK_TIMEOUT=10000"
})
class ConcurrentWithdrawTest {

    @Autowired
    private UserService userService;

    @Autowired
    private AccountService accountService;

    @Autowired
    private TransactionService transactionService;

    @Test
    @DisplayName("IT-C01 25 个线程并发取款：余额不为负、不丢钱")
    void concurrentWithdrawShouldNotOverdraw() throws Exception {
        String username = "conc_" + UUID.randomUUID().toString().substring(0, 8);
        Long userId = userService.register(new RegisterRequest(username, "Student@2026", "并发用户")).id();
        Long accountId = accountService.openAccount(userId).id();
        transactionService.deposit(accountId, new BigDecimal("10000.00"), userId);

        int threads = 25;
        BigDecimal each = new BigDecimal("500.00");
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch startGate = new CountDownLatch(1);
        CountDownLatch doneGate = new CountDownLatch(threads);
        AtomicInteger success = new AtomicInteger();
        AtomicInteger rejected = new AtomicInteger();
        List<Throwable> unexpected = new ArrayList<>();

        for (int i = 0; i < threads; i++) {
            pool.submit(() -> {
                try {
                    startGate.await();
                    try {
                        transactionService.withdraw(accountId, each, userId);
                        success.incrementAndGet();
                    } catch (RuntimeException e) {
                        // 预期中的“余额不足”被拒绝，属于正常分支
                        rejected.incrementAndGet();
                    }
                } catch (Throwable t) {
                    synchronized (unexpected) {
                        unexpected.add(t);
                    }
                } finally {
                    doneGate.countDown();
                }
            });
        }

        startGate.countDown();
        assertTrue(doneGate.await(60, TimeUnit.SECONDS), "并发取款在 60 秒内没有执行完");
        pool.shutdown();

        assertTrue(unexpected.isEmpty(), "出现非预期异常：" + unexpected);

        BigDecimal balance = accountService.getAccount(accountId, userId, "USER").balance();
        BigDecimal expected = new BigDecimal("10000.00")
                .subtract(each.multiply(BigDecimal.valueOf(success.get())));

        assertEquals(0, expected.compareTo(balance), "账实不符：余额=" + balance + "，成功=" + success.get());
        assertTrue(balance.compareTo(BigDecimal.ZERO) >= 0, "余额出现负数：" + balance);
        assertEquals(threads, success.get() + rejected.get(), "成功与失败次数之和应等于线程数");
        assertTrue(success.get() <= 20, "成功次数超过余额允许的最大值：" + success.get());
    }
}
