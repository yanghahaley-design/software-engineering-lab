package com.bank.digital_bank.transaction;

import com.bank.digital_bank.risk.TransferStatsPort;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 风控统计端口的实现：transaction 包内部使用 TransactionRepository 完成统计，
 * risk 包只看到 {@link TransferStatsPort} 接口，不会直接接触别人的 Mapper。
 */
@Component
public class TransferStatsAdapter implements TransferStatsPort {

    private static final String TRANSFER_OUT = "TRANSFER_OUT";

    private final TransactionRepository transactionRepository;

    public TransferStatsAdapter(TransactionRepository transactionRepository) {
        this.transactionRepository = transactionRepository;
    }

    @Override
    public BigDecimal sumTransferOutSince(Long accountId, LocalDateTime startTime) {
        BigDecimal sum = transactionRepository.sumAmountByTypeSince(accountId, TRANSFER_OUT, startTime);
        return sum == null ? BigDecimal.ZERO : sum;
    }

    @Override
    public long countTransferOutSince(Long accountId, LocalDateTime startTime) {
        return transactionRepository.countByAccountIdAndTypeAndCreateTimeAfter(
                accountId, TRANSFER_OUT, startTime);
    }
}
