package com.bank.digital_bank.account;

import com.bank.digital_bank.account.dto.AccountVO;
import com.bank.digital_bank.common.BizException;
import com.bank.digital_bank.common.PageResult;
import com.bank.digital_bank.transaction.TransactionRepository;
import com.bank.digital_bank.transaction.TransactionService;
import com.bank.digital_bank.transaction.dto.BalanceResult;
import com.bank.digital_bank.transaction.dto.TransactionVO;
import com.bank.digital_bank.transaction.dto.TransferResult;
import com.bank.digital_bank.user.UserService;
import com.bank.digital_bank.user.dto.RegisterRequest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.PageRequest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest
@ActiveProfiles("test")
@Transactional
class AccountServiceTest {

    @Autowired
    private UserService userService;

    @Autowired
    private AccountService accountService;

    @Autowired
    private TransactionService transactionService;

    @Autowired
    private AccountRepository accountRepository;

    @Autowired
    private TransactionRepository transactionRepository;

    private Long userId;
    private Long accountId;
    private Long otherUserId;
    private Long otherAccountId;

    @BeforeEach
    void setUp() {
        userId = userService.register(new RegisterRequest("alice", "Student@2026", "Alice")).id();
        accountId = accountService.openAccount(userId).id();

        otherUserId = userService.register(new RegisterRequest("bob", "Student@2026", "Bob")).id();
        otherAccountId = accountService.openAccount(otherUserId).id();
    }

    @Test
    void openAccountShouldCreateAccountForUser() {
        AccountVO account = accountService.openAccount(userId);

        assertNotNull(account.id());
        assertTrue(account.accountNo().startsWith("6222"));
        assertEquals(16, account.accountNo().length());
        assertEquals(0, BigDecimal.ZERO.compareTo(account.balance()));
        assertEquals(0, account.status().intValue());
    }

    @Test
    void depositShouldIncreaseBalanceAndSaveTransaction() {
        BalanceResult result = transactionService.deposit(
                accountId, new BigDecimal("100.00"), userId);

        assertEquals(0, new BigDecimal("100.00").compareTo(result.balance()));
        assertEquals(1, transactionRepository.findByAccountId(
                accountId, PageRequest.of(0, 10)).getTotalElements());
    }

    @Test
    void withdrawShouldDecreaseBalance() {
        transactionService.deposit(accountId, new BigDecimal("100.00"), userId);
        BalanceResult result = transactionService.withdraw(
                accountId, new BigDecimal("40.00"), userId);

        assertEquals(0, new BigDecimal("60.00").compareTo(result.balance()));
    }

    @Test
    void withdrawWithInsufficientBalanceShouldFail() {
        transactionService.deposit(accountId, new BigDecimal("100.00"), userId);

        BizException exception = assertThrows(BizException.class,
                () -> transactionService.withdraw(accountId, new BigDecimal("200.00"), userId));

        assertTrue(exception.getMessage().contains("余额不足"));
        Account account = accountRepository.findById(accountId).orElseThrow();
        assertEquals(0, new BigDecimal("100.00").compareTo(account.getBalance()));
    }

    @Test
    void transferShouldUpdateBothAccountsAndSaveTwoTransactions() {
        transactionService.deposit(accountId, new BigDecimal("1000.00"), userId);
        TransferResult result = transactionService.transfer(
                accountId, otherAccountId, new BigDecimal("200.00"), userId);

        assertEquals(0, new BigDecimal("800.00").compareTo(result.fromBalance()));
        assertEquals(0, new BigDecimal("200.00").compareTo(result.toBalance()));
        // 1 条存款流水 + 转出、转入各 1 条 = 3 条
        assertEquals(3, transactionRepository.count());
    }

    @Test
    void transferOverSingleLimitShouldBeBlockedByRisk() {
        transactionService.deposit(accountId, new BigDecimal("10000.00"), userId);

        BizException exception = assertThrows(BizException.class,
                () -> transactionService.transfer(
                        accountId, otherAccountId, new BigDecimal("6000.00"), userId));

        assertTrue(exception.getMessage().contains("5000"));
        Account account = accountRepository.findById(accountId).orElseThrow();
        assertEquals(0, new BigDecimal("10000.00").compareTo(account.getBalance()));
    }

    @Test
    void transferToFrozenAccountShouldFail() {
        transactionService.deposit(accountId, new BigDecimal("1000.00"), userId);
        accountService.freeze(otherAccountId);

        BizException exception = assertThrows(BizException.class,
                () -> transactionService.transfer(
                        accountId, otherAccountId, new BigDecimal("100.00"), userId));

        assertTrue(exception.getMessage().contains("转入账户已冻结"));

        // 转账在扣款前就被拦截，余额和流水都不应该变化
        Account account = accountRepository.findById(accountId).orElseThrow();
        assertEquals(0, new BigDecimal("1000.00").compareTo(account.getBalance()));
        assertEquals(1, transactionRepository.count());
    }

    @Test
    void frozenAccountCannotDeposit() {
        accountService.freeze(accountId);

        BizException exception = assertThrows(BizException.class,
                () -> transactionService.deposit(accountId, new BigDecimal("100.00"), userId));

        assertTrue(exception.getMessage().contains("冻结"));
    }

    @Test
    void cannotOperateAnotherUsersAccount() {
        BizException exception = assertThrows(BizException.class,
                () -> transactionService.deposit(accountId, new BigDecimal("100.00"), otherUserId));

        assertEquals(403, exception.getCode());
    }

    @Test
    void historyShouldReturnOwnTransactionsInDescOrder() {
        transactionService.deposit(accountId, new BigDecimal("100.00"), userId);
        transactionService.withdraw(accountId, new BigDecimal("30.00"), userId);

        PageResult<TransactionVO> result = transactionService.history(accountId, 1, 10, userId);

        assertEquals(2, result.total());
        assertEquals(2, result.records().size());
        // 按交易时间倒序，后发生的 WITHDRAW 应该排在第一条
        assertEquals("WITHDRAW", result.records().get(0).type());
        assertEquals("DEPOSIT", result.records().get(1).type());
    }

    @Test
    void freezeShouldRecordReasonAndUnfreezeShouldClearIt() {
        AccountVO frozen = accountService.freeze(accountId, "可疑大额转账");
        assertEquals("冻结", frozen.statusText());
        assertEquals("可疑大额转账", frozen.freezeReason());

        AccountVO unfrozen = accountService.unfreeze(accountId);
        assertEquals("正常", unfrozen.statusText());
        assertNull(unfrozen.freezeReason());
    }

    @Test
    void freezeWithoutReasonShouldUseDefaultText() {
        AccountVO frozen = accountService.freeze(accountId);
        assertEquals("管理员冻结", frozen.freezeReason());
    }
}
