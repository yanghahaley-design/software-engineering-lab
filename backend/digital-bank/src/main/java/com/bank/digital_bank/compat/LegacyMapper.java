package com.bank.digital_bank.compat;

import com.bank.digital_bank.account.dto.AccountVO;
import com.bank.digital_bank.compat.dto.LegacyDtos;
import com.bank.digital_bank.transaction.dto.TransactionVO;
import com.bank.digital_bank.user.User;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 后端模型 → 前端契约的字段翻译。
 *
 * <p>前后端字段差异集中在这里，改字段名只改这一个类：</p>
 * <ul>
 *   <li>角色：后端 USER/ADMIN → 前端 CUSTOMER/ADMIN</li>
 *   <li>金额：后端 BigDecimal 元 → 前端 long 分</li>
 *   <li>账户状态：后端 0/1 → 前端 ACTIVE/FROZEN</li>
 *   <li>交易类型：后端 TRANSFER_OUT → 前端 TRANSFER_INTERNAL</li>
 *   <li>时间：LocalDateTime → ISO-8601 字符串</li>
 * </ul>
 */
public final class LegacyMapper {

    /** 前端把 TRANSFER_* 一律当“转出”，转入方在前端没有对应类型，这里映射成存入（金额符号才正确） */
    public static final String TYPE_DEPOSIT = "DEPOSIT";
    public static final String TYPE_WITHDRAW = "WITHDRAW";
    public static final String TYPE_TRANSFER_INTERNAL = "TRANSFER_INTERNAL";
    public static final String TYPE_TRANSFER_EXTERNAL = "TRANSFER_EXTERNAL";

    private static final DateTimeFormatter ISO = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss");
    private static final Pattern TRANSFER_TARGET = Pattern.compile("转账给\\s*(\\d{6,32})");

    private LegacyMapper() {
    }

    /* ==================== 用户 ==================== */

    public static LegacyDtos.User toUser(User user) {
        boolean admin = "ADMIN".equalsIgnoreCase(user.getRole());
        String role = admin ? "ADMIN" : "CUSTOMER";
        String displayName = (user.getRealName() == null || user.getRealName().isBlank())
                ? user.getUsername()
                : user.getRealName();
        String customerNo = (admin ? "A" : "C") + String.format("%08d", user.getId());
        return new LegacyDtos.User(
                String.valueOf(user.getId()),
                user.getUsername(),
                displayName,
                role,
                customerNo,
                admin ? "TRUSTED" : "STANDARD"
        );
    }

    /* ==================== 账户 ==================== */

    public static LegacyDtos.Account toAccount(AccountVO account) {
        long balanceCents = toCents(account.balance());
        boolean frozen = Integer.valueOf(1).equals(account.status());
        return new LegacyDtos.Account(
                String.valueOf(account.id()),
                String.valueOf(account.userId()),
                account.accountNo(),
                accountName(account),
                "CHECKING",
                "CNY",
                balanceCents,
                balanceCents,
                frozen ? "FROZEN" : "ACTIVE",
                1,
                null,
                null
        );
    }

    /**
     * 后端只存账号不存账户别名，这里给前端一个稳定的展示名：
     * 账户类型（由于目前统一是结算账户）+ 账号后四位，方便区分多张卡。
     */
    private static String accountName(AccountVO account) {
        String no = account.accountNo();
        String tail = no != null && no.length() >= 4 ? no.substring(no.length() - 4) : no;
        return "结算账户 · " + tail;
    }

    /* ==================== 交易 ==================== */

    /**
     * 后端流水 → 前端交易。
     *
     * @param tx           后端流水
     * @param ownerUserId  该账户所属用户（前端按 userId 过滤，管理员列表里也只有自己那部分会被用）
     */
    public static LegacyDtos.Transaction toTransaction(TransactionVO tx, Long ownerUserId) {
        String backendType = tx.type() == null ? "" : tx.type();
        boolean credit = "DEPOSIT".equals(backendType) || "TRANSFER_IN".equals(backendType);
        String frontType = switch (backendType) {
            case "WITHDRAW" -> TYPE_WITHDRAW;
            case "TRANSFER_OUT", "TRANSFER_IN" -> TYPE_TRANSFER_INTERNAL;
            default -> TYPE_DEPOSIT;
        };
        String note = tx.remark() == null || tx.remark().isBlank() ? defaultNote(backendType) : tx.remark();
        String targetAccountNo = credit ? null : extractTargetAccountNo(tx.remark());
        String createdAt = toIso(tx.createTime());
        long amountCents = toCents(tx.amount());

        return new LegacyDtos.Transaction(
                "txn_" + tx.id(),
                null,
                ownerUserId == null ? null : String.valueOf(ownerUserId),
                frontType,
                credit && "TRANSFER_IN".equals(backendType) ? null : String.valueOf(tx.accountId()),
                null,
                targetAccountNo,
                null,
                amountCents,
                "SUCCESS",
                "APPROVE",
                0,
                List.of(),
                note,
                null,
                null,
                null,
                createdAt,
                createdAt,
                createdAt
        );
    }

    private static String defaultNote(String backendType) {
        return switch (backendType) {
            case "DEPOSIT" -> "资金存入";
            case "WITHDRAW" -> "资金取出";
            case "TRANSFER_IN" -> "转账转入";
            case "TRANSFER_OUT" -> "转账转出";
            default -> "资金交易";
        };
    }

    /**
     * 转账时后端把对方账号写进了备注（“转账给 6222…（备注：X）”），这里取出来给前端展示“对方 ****”。
     */
    private static String extractTargetAccountNo(String remark) {
        if (remark == null) {
            return null;
        }
        Matcher matcher = TRANSFER_TARGET.matcher(remark);
        return matcher.find() ? matcher.group(1) : null;
    }

    /* ==================== 通用 ==================== */

    public static long toCents(BigDecimal yuan) {
        if (yuan == null) {
            return 0L;
        }
        return yuan.setScale(2, RoundingMode.HALF_UP).movePointRight(2).longValueExact();
    }

    public static String toIso(LocalDateTime time) {
        return time == null ? null : time.format(ISO);
    }
}
