package com.bank.digital_bank.transaction;

import com.bank.digital_bank.account.Account;
import com.bank.digital_bank.account.AccountRepository;
import com.bank.digital_bank.account.AccountService;
import com.bank.digital_bank.common.BizException;
import com.bank.digital_bank.common.PageResult;
import com.bank.digital_bank.risk.RiskService;
import com.bank.digital_bank.transaction.dto.BalanceResult;
import com.bank.digital_bank.transaction.dto.TransactionVO;
import com.bank.digital_bank.transaction.dto.TransferResult;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.Optional;

/**
 * 交易业务：存款、取款、转账、流水查询。
 * 资金操作都加 @Transactional，保证余额和流水同时成功或同时失败。
 *
 * <p>金额统一在入口处做两件事：</p>
 * <ol>
 *   <li>校验正整数位、最多两位小数（避免 100.005 这类数据被数据库静默四舍五入，出现账实不符）；</li>
 *   <li>统一 setScale(2)，保证接口返回的余额和数据库里的 DECIMAL(18,2) 完全一致。</li>
 * </ol>
 */
@Service
public class TransactionService {

    private static final int MAX_PAGE_SIZE = 50;

    /** 只有管理员可以查看任意账户的流水 */
    private static final String ROLE_ADMIN = "ADMIN";

    private final AccountRepository accountRepository;
    private final TransactionRepository transactionRepository;
    private final RiskService riskService;
    private final IdempotencyService idempotencyService;

    public TransactionService(AccountRepository accountRepository,
                              TransactionRepository transactionRepository,
                              RiskService riskService,
                              IdempotencyService idempotencyService) {
        this.accountRepository = accountRepository;
        this.transactionRepository = transactionRepository;
        this.riskService = riskService;
        this.idempotencyService = idempotencyService;
    }

    /**
     * 存款：校验账户属于当前用户、状态正常，然后加余额并记一条 DEPOSIT 流水。
     */
    @Transactional
    public BalanceResult deposit(Long accountId, BigDecimal amount, Long userId, String requestId) {
        BigDecimal value = normalizeAmount(amount, "存款金额");

        Optional<BalanceResult> replay = idempotencyService.findReplay(userId, requestId, BalanceResult.class);
        if (replay.isPresent()) {
            return replay.get();
        }

        Account account = lockAccount(accountId, "账户");
        checkOwner(account, userId, null);
        requireNormal(account, "账户已冻结，无法存款");

        BigDecimal newBalance = account.getBalance().add(value);
        account.setBalance(newBalance);
        accountRepository.save(account);

        Transaction transaction = saveTransaction(account, "DEPOSIT", value, "存款");
        BalanceResult result = new BalanceResult(transaction.getId(), account.getId(), value, newBalance);
        idempotencyService.remember(userId, requestId, "deposit", result);
        return result;
    }

    /**
     * 取款：余额不足时直接抛异常，不会扣款。
     */
    @Transactional
    public BalanceResult withdraw(Long accountId, BigDecimal amount, Long userId, String requestId) {
        BigDecimal value = normalizeAmount(amount, "取款金额");

        Optional<BalanceResult> replay = idempotencyService.findReplay(userId, requestId, BalanceResult.class);
        if (replay.isPresent()) {
            return replay.get();
        }

        Account account = lockAccount(accountId, "账户");
        checkOwner(account, userId, null);
        requireNormal(account, "账户已冻结，无法取款");

        if (account.getBalance().compareTo(value) < 0) {
            throw new BizException("账户余额不足");
        }

        BigDecimal newBalance = account.getBalance().subtract(value);
        account.setBalance(newBalance);
        accountRepository.save(account);

        Transaction transaction = saveTransaction(account, "WITHDRAW", value, "取款");
        BalanceResult result = new BalanceResult(transaction.getId(), account.getId(), value, newBalance);
        idempotencyService.remember(userId, requestId, "withdraw", result);
        return result;
    }

    /**
     * 存款（兼容不带幂等键的旧调用）。
     */
    @Transactional
    public BalanceResult deposit(Long accountId, BigDecimal amount, Long userId) {
        return deposit(accountId, amount, userId, null);
    }

    /**
     * 取款（兼容不带幂等键的旧调用）。
     */
    @Transactional
    public BalanceResult withdraw(Long accountId, BigDecimal amount, Long userId) {
        return withdraw(accountId, amount, userId, null);
    }

    /**
     * 转账（兼容旧调用：只能按账户 ID 指定收款人）。
     */
    @Transactional
    public TransferResult transfer(Long fromAccountId, Long toAccountId, BigDecimal amount, Long userId) {
        return transfer(fromAccountId, toAccountId, null, amount, userId, null, null);
    }

    /**
     * 转账：扣款、入账、两条流水在同一个事务中完成。
     *
     * @param toAccountId 收款账户 ID，与 toAccountNo 二选一
     * @param toAccountNo 收款账号，优先使用（真实场景用户只知道卡号）
     * @param remark      用户自定义备注
     * @param requestId   幂等键
     */
    @Transactional
    public TransferResult transfer(Long fromAccountId, Long toAccountId, String toAccountNo,
                                   BigDecimal amount, Long userId, String requestId, String remark) {
        BigDecimal value = normalizeAmount(amount, "转账金额");
        if (fromAccountId == null) {
            throw new BizException("转出账户 ID 不能为空");
        }

        Optional<TransferResult> replay = idempotencyService.findReplay(userId, requestId, TransferResult.class);
        if (replay.isPresent()) {
            return replay.get();
        }

        Long targetId = resolveTargetAccountId(toAccountId, toAccountNo);
        if (fromAccountId.equals(targetId)) {
            throw new BizException("不能给自己转账");
        }

        // 按账户 ID 从小到大加锁，两个用户互相转账时也不会死锁
        boolean fromFirst = fromAccountId.compareTo(targetId) < 0;
        Account first = lockAccount(fromFirst ? fromAccountId : targetId, "账户");
        Account second = lockAccount(fromFirst ? targetId : fromAccountId, "账户");
        Account fromAccount = fromFirst ? first : second;
        Account toAccount = fromFirst ? second : first;

        checkOwner(fromAccount, userId, null);
        requireNormal(fromAccount, "转出账户已冻结，无法转账");
        requireNormal(toAccount, "转入账户已冻结，无法转账");

        if (fromAccount.getBalance().compareTo(value) < 0) {
            throw new BizException("转出账户余额不足");
        }

        // 风控检查放在真正扣款之前
        riskService.checkTransfer(fromAccountId, value);

        BigDecimal fromBalance = fromAccount.getBalance().subtract(value);
        BigDecimal toBalance = toAccount.getBalance().add(value);
        fromAccount.setBalance(fromBalance);
        toAccount.setBalance(toBalance);
        accountRepository.save(fromAccount);
        accountRepository.save(toAccount);

        String extra = (remark == null || remark.isBlank()) ? "" : "（备注：" + remark.trim() + "）";
        Transaction out = saveTransaction(fromAccount, "TRANSFER_OUT", value,
                "转账给 " + toAccount.getAccountNo() + extra);
        Transaction in = saveTransaction(toAccount, "TRANSFER_IN", value,
                "来自 " + fromAccount.getAccountNo() + extra);

        TransferResult result = new TransferResult(out.getId(), in.getId(),
                fromAccountId, toAccount.getId(), value, fromBalance, toBalance);
        idempotencyService.remember(userId, requestId, "transfer", result);
        return result;
    }

    /**
     * 分页查询某个账户的流水：本人可以查自己的账户，管理员可以查任意账户。
     */
    @Transactional(readOnly = true)
    public PageResult<TransactionVO> history(Long accountId, int page, int size, Long userId, String role) {
        Account account = accountRepository.findById(accountId)
                .orElseThrow(() -> new BizException(404, "账户不存在"));
        checkOwner(account, userId, role);

        int pageNo = Math.max(page, 1);
        int pageSize = Math.min(Math.max(size, 1), MAX_PAGE_SIZE);
        Sort sort = Sort.by(Sort.Order.desc("createTime"), Sort.Order.desc("id"));
        Page<Transaction> result = transactionRepository.findByAccountId(
                accountId, PageRequest.of(pageNo - 1, pageSize, sort));

        List<TransactionVO> records = result.getContent()
                .stream()
                .map(TransactionService::toVO)
                .toList();

        return new PageResult<>(result.getTotalElements(), pageNo, pageSize, records);
    }

    /**
     * 兼容旧调用：不传角色时按普通用户处理。
     */
    @Transactional(readOnly = true)
    public PageResult<TransactionVO> history(Long accountId, int page, int size, Long userId) {
        return history(accountId, page, size, userId, null);
    }

    /**
     * 收款人定位：优先按账号查，其次按账户 ID 查。
     */
    private Long resolveTargetAccountId(Long toAccountId, String toAccountNo) {
        if (toAccountNo != null && !toAccountNo.isBlank()) {
            return accountRepository.findByAccountNo(toAccountNo.trim())
                    .map(Account::getId)
                    .orElseThrow(() -> new BizException(404, "收款账号不存在"));
        }
        if (toAccountId == null) {
            throw new BizException("必须填写收款账号（toAccountNo）或收款账户 ID（toAccountId）");
        }
        return toAccountId;
    }

    /**
     * 加锁读取账户，不存在时返回 404。
     */
    private Account lockAccount(Long accountId, String label) {
        if (accountId == null) {
            throw new BizException(label + " ID 不能为空");
        }
        return accountRepository.findByIdForUpdate(accountId)
                .orElseThrow(() -> new BizException(404, label + "不存在"));
    }

    /**
     * 只能操作自己的账户；管理员在查询类操作上可以查看任意账户。
     */
    private void checkOwner(Account account, Long userId, String role) {
        if (ROLE_ADMIN.equals(role)) {
            return;
        }
        if (!account.getUser().getId().equals(userId)) {
            throw new BizException(403, "无权操作他人的账户");
        }
    }

    private void requireNormal(Account account, String message) {
        if (!Integer.valueOf(AccountService.STATUS_NORMAL).equals(account.getStatus())) {
            throw new BizException(message);
        }
    }

    /**
     * 金额规范化：必须大于 0、最多两位小数，并统一保留两位。
     * 这里显式校验小数位，避免 100.005 被数据库静默四舍五入，导致接口返回值和库内余额不一致。
     */
    private BigDecimal normalizeAmount(BigDecimal amount, String label) {
        if (amount == null || amount.compareTo(BigDecimal.ZERO) <= 0) {
            throw new BizException(label + "必须大于 0");
        }
        if (amount.stripTrailingZeros().scale() > 2) {
            throw new BizException(label + "最多保留两位小数");
        }
        return amount.setScale(2, RoundingMode.UNNECESSARY);
    }

    /**
     * 保存一条流水。
     */
    private Transaction saveTransaction(Account account, String type, BigDecimal amount, String remark) {
        Transaction transaction = new Transaction();
        transaction.setAccount(account);
        transaction.setType(type);
        transaction.setAmount(amount);
        transaction.setRemark(remark);
        return transactionRepository.save(transaction);
    }

    private static TransactionVO toVO(Transaction transaction) {
        return new TransactionVO(
                transaction.getId(),
                transaction.getAccount().getId(),
                transaction.getType(),
                transaction.getAmount(),
                transaction.getRemark(),
                transaction.getCreateTime()
        );
    }
}
