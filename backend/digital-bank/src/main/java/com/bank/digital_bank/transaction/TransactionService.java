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
import java.util.List;

/**
 * 交易业务：存款、取款、转账、流水查询。
 * 资金操作都加 @Transactional，保证余额和流水同时成功或同时失败。
 */
@Service
public class TransactionService {

    private static final int MAX_PAGE_SIZE = 50;

    private final AccountRepository accountRepository;
    private final TransactionRepository transactionRepository;
    private final RiskService riskService;

    public TransactionService(AccountRepository accountRepository,
                              TransactionRepository transactionRepository,
                              RiskService riskService) {
        this.accountRepository = accountRepository;
        this.transactionRepository = transactionRepository;
        this.riskService = riskService;
    }

    /**
     * 存款：校验账户属于当前用户、状态正常，然后加余额并记一条 DEPOSIT 流水。
     */
    @Transactional
    public BalanceResult deposit(Long accountId, BigDecimal amount, Long userId) {
        requirePositive(amount, "存款金额");

        Account account = lockAccount(accountId, "账户");
        checkOwner(account, userId);
        requireNormal(account, "账户已冻结，无法存款");

        BigDecimal newBalance = account.getBalance().add(amount);
        account.setBalance(newBalance);
        accountRepository.save(account);

        Transaction transaction = saveTransaction(account, "DEPOSIT", amount, "存款");
        return new BalanceResult(transaction.getId(), account.getId(), amount, newBalance);
    }

    /**
     * 取款：余额不足时直接抛异常，不会扣款。
     */
    @Transactional
    public BalanceResult withdraw(Long accountId, BigDecimal amount, Long userId) {
        requirePositive(amount, "取款金额");

        Account account = lockAccount(accountId, "账户");
        checkOwner(account, userId);
        requireNormal(account, "账户已冻结，无法取款");

        if (account.getBalance().compareTo(amount) < 0) {
            throw new BizException("账户余额不足");
        }

        BigDecimal newBalance = account.getBalance().subtract(amount);
        account.setBalance(newBalance);
        accountRepository.save(account);

        Transaction transaction = saveTransaction(account, "WITHDRAW", amount, "取款");
        return new BalanceResult(transaction.getId(), account.getId(), amount, newBalance);
    }

    /**
     * 转账：扣款、入账、两条流水在同一个事务中完成。
     */
    @Transactional
    public TransferResult transfer(Long fromAccountId, Long toAccountId,
                                   BigDecimal amount, Long userId) {
        requirePositive(amount, "转账金额");
        if (fromAccountId == null || toAccountId == null) {
            throw new BizException("转出账户和转入账户不能为空");
        }
        if (fromAccountId.equals(toAccountId)) {
            throw new BizException("不能给自己转账");
        }

        // 按账户 ID 从小到大加锁，两个用户互相转账时也不会死锁
        boolean fromFirst = fromAccountId.compareTo(toAccountId) < 0;
        Account first = lockAccount(fromFirst ? fromAccountId : toAccountId, "账户");
        Account second = lockAccount(fromFirst ? toAccountId : fromAccountId, "账户");
        Account fromAccount = fromFirst ? first : second;
        Account toAccount = fromFirst ? second : first;

        checkOwner(fromAccount, userId);
        requireNormal(fromAccount, "转出账户已冻结，无法转账");
        requireNormal(toAccount, "转入账户已冻结，无法转账");

        if (fromAccount.getBalance().compareTo(amount) < 0) {
            throw new BizException("转出账户余额不足");
        }

        // 风控检查放在真正扣款之前
        riskService.checkTransfer(fromAccountId, amount);

        BigDecimal fromBalance = fromAccount.getBalance().subtract(amount);
        BigDecimal toBalance = toAccount.getBalance().add(amount);
        fromAccount.setBalance(fromBalance);
        toAccount.setBalance(toBalance);
        accountRepository.save(fromAccount);
        accountRepository.save(toAccount);

        Transaction out = saveTransaction(fromAccount, "TRANSFER_OUT", amount,
                "转账给 " + toAccount.getAccountNo());
        Transaction in = saveTransaction(toAccount, "TRANSFER_IN", amount,
                "来自 " + fromAccount.getAccountNo());

        return new TransferResult(out.getId(), in.getId(),
                fromAccountId, toAccountId, amount, fromBalance, toBalance);
    }

    /**
     * 分页查询某个账户的流水，只能查自己的账户。
     */
    @Transactional(readOnly = true)
    public PageResult<TransactionVO> history(Long accountId, int page, int size, Long userId) {
        Account account = accountRepository.findById(accountId)
                .orElseThrow(() -> new BizException(404, "账户不存在"));
        checkOwner(account, userId);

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
     * 只能操作自己的账户。
     */
    private void checkOwner(Account account, Long userId) {
        if (!account.getUser().getId().equals(userId)) {
            throw new BizException(403, "无权操作他人的账户");
        }
    }

    private void requireNormal(Account account, String message) {
        if (!Integer.valueOf(AccountService.STATUS_NORMAL).equals(account.getStatus())) {
            throw new BizException(message);
        }
    }

    private void requirePositive(BigDecimal amount, String label) {
        if (amount == null || amount.compareTo(BigDecimal.ZERO) <= 0) {
            throw new BizException(label + "必须大于 0");
        }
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
