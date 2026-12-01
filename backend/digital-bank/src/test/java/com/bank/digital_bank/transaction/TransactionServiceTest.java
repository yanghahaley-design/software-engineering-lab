package com.bank.digital_bank.transaction;

import com.bank.digital_bank.account.AccountService;
import com.bank.digital_bank.account.dto.AccountVO;
import com.bank.digital_bank.common.BizException;
import com.bank.digital_bank.common.PageResult;
import com.bank.digital_bank.transaction.dto.BalanceResult;
import com.bank.digital_bank.transaction.dto.TransactionVO;
import com.bank.digital_bank.transaction.dto.TransferResult;
import com.bank.digital_bank.user.UserService;
import com.bank.digital_bank.user.dto.RegisterRequest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 交易模块组件测试。
 *
 * <p>用例编号与 docs/TEST.md 的表 4-1（基本路径法）、表 4-2（等价类划分）一一对应：</p>
 * <ul>
 *   <li>UT-T01 存款基本路径：余额增加、写入 1 条 DEPOSIT 流水；</li>
 *   <li>UT-T02 取款余额不足：抛 BizException，余额与流水都不变；</li>
 *   <li>UT-T03 金额小数位超过 2 位（无效等价类 100.005）：拒绝并提示“两位小数”；</li>
 *   <li>UT-T04 金额为 0 / 负数（无效等价类）：拒绝；</li>
 *   <li>UT-T05 同一 requestId 重复存款（有效等价类：重复提交）：只入账一次并回放结果；</li>
 *   <li>UT-T06 同一 requestId 重复转账：只产生 2 条流水（转出 + 转入）；</li>
 *   <li>UT-T07 按收款账号转账成功：双方余额正确、流水各 1 条；</li>
 *   <li>UT-T08 收款账号不存在：404；</li>
 *   <li>UT-T09 自己转自己：拒绝；</li>
 *   <li>UT-T10 单笔超过 5000（风控规则 1）：拒绝且不扣款；</li>
 *   <li>UT-T11 单日累计超过 20000（风控规则 2）：第 5 笔 5000 被拒绝；</li>
 *   <li>UT-T12 1 分钟内第 6 笔（风控规则 3）：拒绝；</li>
 *   <li>UT-T13 管理员可以查询他人流水，普通用户 403。</li>
 * </ul>
 */
@SpringBootTest
@ActiveProfiles("test")
@Transactional
class TransactionServiceTest {

    @Autowired
    private UserService userService;

    @Autowired
    private AccountService accountService;

    @Autowired
    private TransactionService transactionService;

    @Autowired
    private TransactionRepository transactionRepository;

    private Long userId;
    private Long accountId;
    private Long otherUserId;
    private Long otherAccountId;

    @BeforeEach
    void setUp() {
        userId = userService.register(new RegisterRequest("trans_alice", "Student@2026", "Alice")).id();
        accountId = accountService.openAccount(userId).id();
        otherUserId = userService.register(new RegisterRequest("trans_bob", "Student@2026", "Bob")).id();
        otherAccountId = accountService.openAccount(otherUserId).id();
    }

    private String accountNoOf(Long id, Long ownerId) {
        AccountVO vo = accountService.getAccount(id, ownerId, "USER");
        return vo.accountNo();
    }

    @Test
    @DisplayName("UT-T01 存款：余额增加并写入 1 条 DEPOSIT 流水")
    void depositShouldIncreaseBalance() {
        BalanceResult result = transactionService.deposit(accountId, new BigDecimal("100.00"), userId);

        assertEquals(0, new BigDecimal("100.00").compareTo(result.balance()));
        assertEquals(1, transactionRepository.count());
    }

    @Test
    @DisplayName("UT-T02 取款余额不足：抛异常且余额、流水都不变")
    void withdrawWithInsufficientBalanceShouldFail() {
        transactionService.deposit(accountId, new BigDecimal("100.00"), userId);

        BizException exception = assertThrows(BizException.class,
                () -> transactionService.withdraw(accountId, new BigDecimal("200.00"), userId));

        assertTrue(exception.getMessage().contains("余额不足"));
        assertEquals(1, transactionRepository.count());
    }

    @Test
    @DisplayName("UT-T03 金额三位小数：拒绝，避免库内静默四舍五入")
    void amountWithThreeDecimalsShouldBeRejected() {
        BizException exception = assertThrows(BizException.class,
                () -> transactionService.deposit(accountId, new BigDecimal("100.005"), userId));

        assertTrue(exception.getMessage().contains("两位小数"));
        assertEquals(0, transactionRepository.count());
    }

    @Test
    @DisplayName("UT-T04 金额为 0 或负数：拒绝")
    void nonPositiveAmountShouldBeRejected() {
        assertThrows(BizException.class,
                () -> transactionService.deposit(accountId, BigDecimal.ZERO, userId));
        assertThrows(BizException.class,
                () -> transactionService.withdraw(accountId, new BigDecimal("-1.00"), userId));
    }

    @Test
    @DisplayName("UT-T05 同一 requestId 重复存款：只入账一次并回放上次结果")
    void duplicateDepositWithSameRequestIdShouldReplay() {
        BalanceResult first = transactionService.deposit(
                accountId, new BigDecimal("100.00"), userId, "dep-0001");
        BalanceResult second = transactionService.deposit(
                accountId, new BigDecimal("100.00"), userId, "dep-0001");

        assertEquals(first.transactionId(), second.transactionId());
        assertEquals(0, first.balance().compareTo(second.balance()));
        assertEquals(1, transactionRepository.count());
        assertEquals(0, new BigDecimal("100.00").compareTo(
                accountService.getAccount(accountId, userId, "USER").balance()));
    }

    @Test
    @DisplayName("UT-T06 同一 requestId 重复转账：只产生 2 条流水")
    void duplicateTransferWithSameRequestIdShouldReplay() {
        transactionService.deposit(accountId, new BigDecimal("1000.00"), userId);
        String targetNo = accountNoOf(otherAccountId, otherUserId);

        transactionService.transfer(accountId, null, targetNo,
                new BigDecimal("200.00"), userId, "tr-0001", "学费");
        transactionService.transfer(accountId, null, targetNo,
                new BigDecimal("200.00"), userId, "tr-0001", "学费");

        // 1 条存款 + 转出 + 转入 = 3 条，重复的那次没有新增流水
        assertEquals(3, transactionRepository.count());
        assertEquals(0, new BigDecimal("800.00").compareTo(
                accountService.getAccount(accountId, userId, "USER").balance()));
        assertEquals(0, new BigDecimal("200.00").compareTo(
                accountService.getAccount(otherAccountId, otherUserId, "USER").balance()));
    }

    @Test
    @DisplayName("UT-T07 按收款账号转账：双方余额与流水正确")
    void transferByAccountNoShouldSucceed() {
        transactionService.deposit(accountId, new BigDecimal("500.00"), userId);
        String targetNo = accountNoOf(otherAccountId, otherUserId);

        TransferResult result = transactionService.transfer(
                accountId, null, targetNo, new BigDecimal("120.00"), userId, null, null);

        assertEquals(result.toAccountId(), otherAccountId);
        assertEquals(0, new BigDecimal("380.00").compareTo(
                accountService.getAccount(accountId, userId, "USER").balance()));
        assertEquals(0, new BigDecimal("120.00").compareTo(
                accountService.getAccount(otherAccountId, otherUserId, "USER").balance()));
    }

    @Test
    @DisplayName("UT-T08 收款账号不存在：404")
    void transferToUnknownAccountNoShouldReturn404() {
        transactionService.deposit(accountId, new BigDecimal("500.00"), userId);

        BizException exception = assertThrows(BizException.class,
                () -> transactionService.transfer(accountId, null, "6222999999999999",
                        new BigDecimal("10.00"), userId, null, null));

        assertEquals(404, exception.getCode());
    }

    @Test
    @DisplayName("UT-T09 自己转自己：拒绝")
    void transferToSelfShouldFail() {
        transactionService.deposit(accountId, new BigDecimal("500.00"), userId);
        String ownNo = accountNoOf(accountId, userId);

        BizException exception = assertThrows(BizException.class,
                () -> transactionService.transfer(accountId, null, ownNo,
                        new BigDecimal("10.00"), userId, null, null));

        assertTrue(exception.getMessage().contains("自己"));
    }

    @Test
    @DisplayName("UT-T10 单笔超过 5000：风控拒绝且不扣款")
    void transferOverSingleLimitShouldBeBlocked() {
        transactionService.deposit(accountId, new BigDecimal("10000.00"), userId);

        BizException exception = assertThrows(BizException.class,
                () -> transactionService.transfer(accountId, otherAccountId,
                        new BigDecimal("6000.00"), userId));

        assertTrue(exception.getMessage().contains("5000"));
        assertEquals(0, new BigDecimal("10000.00").compareTo(
                accountService.getAccount(accountId, userId, "USER").balance()));
    }

    @Test
    @DisplayName("UT-T11 单日累计超过 20000：第 5 笔 5000 被拒绝")
    void transferOverDailyLimitShouldBeBlocked() {
        transactionService.deposit(accountId, new BigDecimal("50000.00"), userId);

        for (int i = 0; i < 4; i++) {
            transactionService.transfer(accountId, otherAccountId, new BigDecimal("5000.00"), userId);
        }

        BizException exception = assertThrows(BizException.class,
                () -> transactionService.transfer(accountId, otherAccountId,
                        new BigDecimal("5000.00"), userId));

        assertTrue(exception.getMessage().contains("20000"));
        // 只扣了 4 笔，共 20000
        assertEquals(0, new BigDecimal("30000.00").compareTo(
                accountService.getAccount(accountId, userId, "USER").balance()));
    }

    @Test
    @DisplayName("UT-T12 1 分钟内第 6 笔转账：风控拒绝")
    void transferOverMinuteLimitShouldBeBlocked() {
        transactionService.deposit(accountId, new BigDecimal("10000.00"), userId);

        for (int i = 0; i < 5; i++) {
            transactionService.transfer(accountId, otherAccountId, new BigDecimal("100.00"), userId);
        }

        BizException exception = assertThrows(BizException.class,
                () -> transactionService.transfer(accountId, otherAccountId,
                        new BigDecimal("100.00"), userId));

        assertTrue(exception.getMessage().contains("1 分钟"));
    }

    @Test
    @DisplayName("UT-T13 流水权限：本人可查，管理员可查任意账户，他人 403")
    void historyPermissionShouldBeConsistent() {
        transactionService.deposit(accountId, new BigDecimal("100.00"), userId);

        PageResult<TransactionVO> own = transactionService.history(accountId, 1, 10, userId, "USER");
        assertEquals(1, own.total());

        PageResult<TransactionVO> admin = transactionService.history(accountId, 1, 10, otherUserId, "ADMIN");
        assertEquals(1, admin.total());

        BizException exception = assertThrows(BizException.class,
                () -> transactionService.history(accountId, 1, 10, otherUserId, "USER"));
        assertEquals(403, exception.getCode());
    }
}
