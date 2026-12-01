package com.bank.digital_bank.risk;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 风控模块需要的交易统计数据。
 *
 * <p>设计文档规定“各模块只能通过 Service 接口互相调用，禁止跨包直接操作对方的 Mapper”，
 * 所以这里在 risk 包内声明一个端口接口，由 transaction 包实现（依赖方向 transaction → risk），
 * 风控代码不再直接依赖 TransactionRepository。</p>
 */
public interface TransferStatsPort {

    /**
     * 统计某个时间点之后该账户的转账转出总额。
     */
    BigDecimal sumTransferOutSince(Long accountId, LocalDateTime startTime);

    /**
     * 统计某个时间点之后该账户的转账转出笔数。
     */
    long countTransferOutSince(Long accountId, LocalDateTime startTime);
}
