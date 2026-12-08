package com.bank.digital_bank.compat.dto;

import java.util.List;

/**
 * 前端（frontend/app.js）现有契约的数据模型。
 *
 * <p>这些 record 只负责“后端数据 → 前端字段名”的翻译，字段名、类型（金额用“分”的整数）
 * 与 frontend 里的 mock 保持一致，因此前端一行都不用改。真正的业务规则仍然在
 * user / account / transaction / risk 四个模块里，本包只做接口适配。</p>
 *
 * <p>注意：金额一律用 long 表示“分”，避免 JS 浮点误差；后端内部仍是 BigDecimal 元。</p>
 */
public final class LegacyDtos {

    private LegacyDtos() {
    }

    /* ==================== 用户与会话 ==================== */

    /** 前端 state.user，字段见 demo-api.js 的 publicUser() */
    public record User(
            String id,
            String username,
            String displayName,
            String role,
            String customerNo,
            String riskTier
    ) {
    }

    /** POST /api/login 的返回：前端直接读 result.token / result.user */
    public record LoginResult(String token, User user) {
    }

    /** GET /api/session 的返回 */
    public record Session(User user) {
    }

    /** POST /api/login 的请求体 */
    public record LoginRequest(String username, String password) {
    }

    /* ==================== 账户 ==================== */

    /** 前端 state.accounts 的元素，余额用分 */
    public record Account(
            String id,
            String userId,
            String accountNo,
            String accountName,
            String accountType,
            String currency,
            long balanceCents,
            long availableBalanceCents,
            String status,
            int version,
            String createdAt,
            String updatedAt
    ) {
    }

    public record AccountList(List<Account> accounts) {
    }

    /* ==================== 交易 ==================== */

    public record RiskReason(String level, String code, String message) {
    }

    /** 前端 state.transactions 的元素 */
    public record Transaction(
            String id,
            String requestId,
            String userId,
            String type,
            String sourceAccountId,
            String targetAccountId,
            String targetAccountNo,
            String externalBankCode,
            long amountCents,
            String status,
            String riskDecision,
            int riskScore,
            List<RiskReason> riskReasons,
            String note,
            String failureReason,
            String externalReference,
            String reviewedBy,
            String createdAt,
            String updatedAt,
            String completedAt
    ) {
    }

    public record TransactionList(List<Transaction> transactions) {
    }

    /** POST /api/transactions 的请求体（前端 submitTransaction 组装的 payload） */
    public record CreateTransactionRequest(
            String requestId,
            String type,
            String accountId,
            Long amountCents,
            String note,
            String targetAccountNo,
            String externalBankCode,
            Integer clientHour
    ) {
    }

    /** POST /api/transactions 的返回：前端读 result.transaction */
    public record CreatedTransaction(Transaction transaction) {
    }

    /* ==================== 流水（余额明细） ==================== */

    public record LedgerEntry(
            String id,
            String accountId,
            String accountNo,
            String accountName,
            String transactionId,
            String direction,
            long amountCents,
            long balanceAfterCents,
            String description,
            String createdAt
    ) {
    }

    public record LedgerList(List<LedgerEntry> entries) {
    }

    /* ==================== 错误结构 ==================== */

    /** 前端读 payload.error.message / payload.error.code */
    public record Error(String code, String message) {
    }

    public record ErrorResponse(Error error) {
    }
}
