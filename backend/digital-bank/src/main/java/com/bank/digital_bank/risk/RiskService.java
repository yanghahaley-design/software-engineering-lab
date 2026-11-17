package com.bank.digital_bank.risk;

import com.bank.digital_bank.common.BizException;
import com.bank.digital_bank.transaction.TransactionRepository;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 风控业务：转账前检查金额和频率。
 * 课程项目采用三条简单规则，规则值集中写在这里，方便修改。
 */
@Service
public class RiskService {

    /** 单笔最多 5000 元 */
    private static final BigDecimal MAX_SINGLE_AMOUNT = new BigDecimal("5000");

    /** 单日累计转出最多 20000 元 */
    private static final BigDecimal MAX_DAILY_AMOUNT = new BigDecimal("20000");

    /** 1 分钟内最多 5 笔转出 */
    private static final int MAX_TRANSFER_PER_MINUTE = 5;

    private final TransactionRepository transactionRepository;

    public RiskService(TransactionRepository transactionRepository) {
        this.transactionRepository = transactionRepository;
    }

    /**
     * 转账前调用，命中任意一条规则就抛异常，事务不会继续执行。
     */
    public void checkTransfer(Long accountId, BigDecimal amount) {
        // 规则 1：单笔限额
        if (amount.compareTo(MAX_SINGLE_AMOUNT) > 0) {
            throw new BizException("触发风控：单笔转账金额不能超过 5000 元");
        }

        // 规则 2：单日累计限额（包含取款和之前的转出）
        LocalDateTime startOfDay = LocalDate.now().atStartOfDay();
        BigDecimal todayOut = transactionRepository.sumOutAmountSince(accountId, startOfDay);
        if (todayOut == null) {
            todayOut = BigDecimal.ZERO;
        }
        if (todayOut.add(amount).compareTo(MAX_DAILY_AMOUNT) > 0) {
            throw new BizException("触发风控：今日累计转出金额不能超过 20000 元");
        }

        // 规则 3：1 分钟内转账次数限制
        long recentCount = transactionRepository.countByAccountIdAndTypeAndCreateTimeAfter(
                accountId, "TRANSFER_OUT", LocalDateTime.now().minusMinutes(1));
        if (recentCount >= MAX_TRANSFER_PER_MINUTE) {
            throw new BizException("触发风控：1 分钟内转账次数过多，请稍后再试");
        }
    }
}
