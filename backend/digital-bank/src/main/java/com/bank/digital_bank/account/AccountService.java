package com.bank.digital_bank.account;

import com.bank.digital_bank.account.dto.AccountVO;
import com.bank.digital_bank.common.BizException;
import com.bank.digital_bank.user.User;
import com.bank.digital_bank.user.UserRepository;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

/**
 * 账户业务：开户、查询账户、冻结/解冻、余额写回。
 *
 * <p>本类是 account 模块唯一对外暴露的业务入口：其它模块（transaction）需要给账户加锁、
 * 按账号找账户、写回余额时，都必须调用这里的方法，不能直接注入 AccountRepository。
 * 这样既符合设计文档“各模块只能通过 Service 接口互相调用”的约束，
 * 也保证余额的读写只有一个出口。</p>
 */
@Service
public class AccountService {

    public static final int STATUS_NORMAL = 0;
    public static final int STATUS_FROZEN = 1;

    private final AccountRepository accountRepository;
    private final UserRepository userRepository;

    public AccountService(AccountRepository accountRepository, UserRepository userRepository) {
        this.accountRepository = accountRepository;
        this.userRepository = userRepository;
    }

    /**
     * 为当前用户开立一个账户，初始余额为 0。
     */
    @Transactional
    public AccountVO openAccount(Long userId) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new BizException(404, "用户不存在"));

        Account account = new Account();
        account.setAccountNo(generateAccountNo());
        account.setBalance(BigDecimal.ZERO);
        account.setStatus(STATUS_NORMAL);
        account.setUser(user);
        accountRepository.save(account);

        return toVO(account);
    }

    /**
     * 生成 16 位账号：6222 + 12 位随机数。
     * 极小概率重复时重新生成。
     */
    private String generateAccountNo() {
        String accountNo;
        do {
            long random = ThreadLocalRandom.current().nextLong(1_000_000_000_000L);
            accountNo = "6222" + String.format("%012d", random);
        } while (accountRepository.existsByAccountNo(accountNo));
        return accountNo;
    }

    @Transactional(readOnly = true)
    public List<AccountVO> listByUser(Long userId) {
        return accountRepository.findByUserIdOrderByIdAsc(userId)
                .stream()
                .map(AccountService::toVO)
                .toList();
    }

    /**
     * 管理员查看所有账户。
     */
    @Transactional(readOnly = true)
    public List<AccountVO> listAll() {
        return accountRepository.findAll(Sort.by(Sort.Direction.ASC, "id"))
                .stream()
                .map(AccountService::toVO)
                .toList();
    }

    /**
     * 查询账户详情：本人或管理员可以查看。
     */
    @Transactional(readOnly = true)
    public AccountVO getAccount(Long accountId, Long userId, String role) {
        Account account = requireById(accountId);
        checkViewable(account, userId, role);
        return toVO(account);
    }

    /**
     * 按主键取账户实体（不存在返回 404），供交易模块在同一事务内使用。
     */
    @Transactional(readOnly = true)
    public Account requireById(Long accountId) {
        if (accountId == null) {
            throw new BizException("账户 ID 不能为空");
        }
        return accountRepository.findById(accountId)
                .orElseThrow(() -> new BizException(404, "账户不存在"));
    }

    /**
     * 按账号取账户实体（不存在返回 404），转账时用户只知道对方卡号。
     */
    @Transactional(readOnly = true)
    public Account requireByAccountNo(String accountNo) {
        return accountRepository.findByAccountNo(accountNo)
                .orElseThrow(() -> new BizException(404, "收款账号不存在"));
    }

    /**
     * 悲观写锁读取账户：同一个账户的资金操作串行执行，避免并发超扣。
     * 必须在事务中调用（由调用方的 @Transactional 提供事务）。
     */
    @Transactional
    public Account lockForUpdate(Long accountId, String label) {
        if (accountId == null) {
            throw new BizException(label + " ID 不能为空");
        }
        return accountRepository.findByIdForUpdate(accountId)
                .orElseThrow(() -> new BizException(404, label + "不存在"));
    }

    /**
     * 写回账户余额。余额只能通过这个入口修改，方便统一做审计和精度控制。
     */
    @Transactional
    public void updateBalance(Account account, BigDecimal newBalance) {
        if (newBalance == null || newBalance.compareTo(BigDecimal.ZERO) < 0) {
            throw new BizException("账户余额不能为负数");
        }
        account.setBalance(newBalance.setScale(2, java.math.RoundingMode.UNNECESSARY));
        accountRepository.save(account);
    }

    /**
     * 冻结账户（管理员操作）。冻结后不能存款、取款、转账。
     */
    @Transactional
    public AccountVO freeze(Long accountId, String reason) {
        Account account = lockForUpdate(accountId, "账户");
        account.setStatus(STATUS_FROZEN);
        account.setFreezeReason((reason == null || reason.isBlank()) ? "管理员冻结" : reason.trim());
        account.setFreezeTime(LocalDateTime.now());
        accountRepository.save(account);
        return toVO(account);
    }

    /**
     * 冻结账户（兼容旧调用，不写原因）。
     */
    @Transactional
    public AccountVO freeze(Long accountId) {
        return freeze(accountId, null);
    }

    /**
     * 解冻账户（管理员操作）。
     */
    @Transactional
    public AccountVO unfreeze(Long accountId) {
        Account account = lockForUpdate(accountId, "账户");
        account.setStatus(STATUS_NORMAL);
        account.setFreezeReason(null);
        account.setFreezeTime(null);
        accountRepository.save(account);
        return toVO(account);
    }

    /**
     * 只能查看自己的账户，管理员可以查看任意账户。
     */
    private void checkViewable(Account account, Long userId, String role) {
        boolean isAdmin = "ADMIN".equals(role);
        if (!isAdmin && !account.getUser().getId().equals(userId)) {
            throw new BizException(403, "无权查看他人的账户");
        }
    }

    public static AccountVO toVO(Account account) {
        String statusText = Integer.valueOf(STATUS_FROZEN).equals(account.getStatus()) ? "冻结" : "正常";
        return new AccountVO(
                account.getId(),
                account.getAccountNo(),
                account.getBalance(),
                account.getStatus(),
                statusText,
                account.getUser().getId(),
                account.getUser().getUsername(),
                account.getFreezeReason()
        );
    }
}
