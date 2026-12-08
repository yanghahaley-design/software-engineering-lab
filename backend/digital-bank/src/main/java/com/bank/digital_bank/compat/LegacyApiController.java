package com.bank.digital_bank.compat;

import com.bank.digital_bank.account.AccountService;
import com.bank.digital_bank.account.dto.AccountVO;
import com.bank.digital_bank.common.BizException;
import com.bank.digital_bank.common.PageResult;
import com.bank.digital_bank.compat.dto.LegacyDtos;
import com.bank.digital_bank.transaction.TransactionService;
import com.bank.digital_bank.transaction.dto.BalanceResult;
import com.bank.digital_bank.transaction.dto.TransactionVO;
import com.bank.digital_bank.transaction.dto.TransferResult;
import com.bank.digital_bank.user.UserService;
import com.bank.digital_bank.user.dto.LoginResponse;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * 前端兼容层（BFF）。
 *
 * <p>前端 frontend/app.js 是按“演示契约”写的：接口路径是 {@code /api/login}、{@code /api/accounts}、
 * {@code /api/ledger}，金额用“分”，角色是 CUSTOMER/ADMIN，交易只有一个统一入口
 * {@code POST /api/transactions}。后端则是 {@code /api/auth/login}、{@code /api/accounts/my}、
 * BigDecimal 元、USER/ADMIN、deposit/withdraw/transfer 三个接口。</p>
 *
 * <p>本类不加任何业务逻辑，只做“路径 + 字段”的翻译，然后调用 user / account / transaction
 * 三个模块已有的 Service，因此前端不需要改一行代码，也不会绕过任何校验（幂等、金额精度、
 * 风控、冻结状态、权限都在原 Service 里）。</p>
 *
 * <p>返回体刻意<b>不</b>包 {@code {code,message,data}}：前端真实模式直接读 {@code result.token}、
 * {@code payload.accounts}，错误体读 {@code payload.error.message}，所以这里返回裸对象，
 * 错误由 {@link LegacyExceptionHandler} 转成 {@code {error:{code,message}}}。</p>
 */
@RestController
@RequestMapping("/api")
public class LegacyApiController {

    private static final int MAX_LIMIT = 100;

    private final UserService userService;
    private final AccountService accountService;
    private final TransactionService transactionService;

    public LegacyApiController(UserService userService,
                               AccountService accountService,
                               TransactionService transactionService) {
        this.userService = userService;
        this.accountService = accountService;
        this.transactionService = transactionService;
    }

    /* ==================== 登录与会话 ==================== */

    @PostMapping("/login")
    public LegacyDtos.LoginResult login(@RequestBody LegacyDtos.LoginRequest request) {
        if (request == null || request.username() == null || request.username().isBlank()
                || request.password() == null || request.password().isEmpty()) {
            throw new BizException(400, "请输入用户名和密码");
        }
        LoginResponse response = userService.login(
                new com.bank.digital_bank.user.dto.LoginRequest(request.username().trim(), request.password()));
        return new LegacyDtos.LoginResult(
                response.token(),
                LegacyMapper.toUser(userService.getById(response.user().id())));
    }

    @GetMapping("/session")
    public LegacyDtos.Session session(@RequestAttribute("userId") Long userId) {
        return new LegacyDtos.Session(LegacyMapper.toUser(userService.getById(userId)));
    }

    /* ==================== 账户 ==================== */

    @GetMapping("/accounts")
    public LegacyDtos.AccountList accounts(@RequestAttribute("userId") Long userId) {
        List<LegacyDtos.Account> accounts = accountService.listByUser(userId).stream()
                .map(LegacyMapper::toAccount)
                .toList();
        return new LegacyDtos.AccountList(accounts);
    }

    /* ==================== 交易列表 ==================== */

    /**
     * 不带 accountId 的 GET /api/transactions：前端要的是“我的全部交易”。
     * 带 accountId 的请求仍由 TransactionController 处理（用 params 条件区分映射）。
     */
    @GetMapping(value = "/transactions", params = "!accountId")
    public LegacyDtos.TransactionList transactions(
            @RequestParam(defaultValue = "100") int limit,
            @RequestAttribute("userId") Long userId,
            @RequestAttribute("role") String role) {
        List<AccountVO> accounts = accountService.listByUser(userId);
        return new LegacyDtos.TransactionList(collect(accounts, userId, role, limit));
    }

    @GetMapping("/admin/transactions")
    public LegacyDtos.TransactionList adminTransactions(
            @RequestParam(defaultValue = "100") int limit,
            @RequestAttribute("userId") Long userId,
            @RequestAttribute("role") String role) {
        requireAdmin(role);
        // 管理员看全行流水：遍历所有账户的流水后合并排序
        return new LegacyDtos.TransactionList(collect(accountService.listAll(), userId, role, limit));
    }

    /**
     * 人工复核接口。后端没有“待复核”状态（风控是直接拦截），为了前端按钮不报 404 保留此路由，
     * 统一返回 409 说明原因。
     */
    @PostMapping("/admin/transactions/{id}/review")
    public LegacyDtos.CreatedTransaction review(@PathVariable("id") String id,
                                                @RequestAttribute("role") String role) {
        requireAdmin(role);
        throw new BizException(409, "该交易不处于待复核状态（当前风控策略为直接拦截，未开启人工复核）");
    }

    /* ==================== 流水明细 ==================== */

    /**
     * 余额明细：前端用它显示“每次变动后还剩多少”。
     * 后端流水不存变动后余额，这里按时间正序从当前余额倒推起点，再累加得到 balanceAfterCents。
     */
    @GetMapping("/ledger")
    public LegacyDtos.LedgerList ledger(
            @RequestParam(defaultValue = "100") int limit,
            @RequestAttribute("userId") Long userId,
            @RequestAttribute("role") String role) {
        int size = clampLimit(limit);
        List<LegacyDtos.LedgerEntry> entries = new ArrayList<>();

        for (AccountVO account : accountService.listByUser(userId)) {
            List<TransactionVO> asc = new ArrayList<>(
                    transactionService.history(account.id(), 1, size, userId, role).records());
            asc.sort(Comparator.comparing(TransactionVO::createTime));

            long running = LegacyMapper.toCents(account.balance())
                    - asc.stream().mapToLong(LegacyApiController::signedCents).sum();

            for (TransactionVO tx : asc) {
                running += signedCents(tx);
                entries.add(new LegacyDtos.LedgerEntry(
                        "led_" + tx.id(),
                        String.valueOf(account.id()),
                        account.accountNo(),
                        LegacyMapper.toAccount(account).accountName(),
                        "txn_" + tx.id(),
                        signedCents(tx) >= 0 ? "CREDIT" : "DEBIT",
                        Math.abs(LegacyMapper.toCents(tx.amount())),
                        running,
                        tx.remark() == null || tx.remark().isBlank() ? "资金变动" : tx.remark(),
                        LegacyMapper.toIso(tx.createTime())
                ));
            }
        }

        entries.sort(Comparator.comparing(LegacyDtos.LedgerEntry::createdAt, Comparator.nullsLast(Comparator.naturalOrder()))
                .reversed());
        if (entries.size() > size) {
            entries = new ArrayList<>(entries.subList(0, size));
        }
        return new LegacyDtos.LedgerList(entries);
    }

    /* ==================== 统一交易入口 ==================== */

    /**
     * 前端只有一个入口，按 type 分发到后端的存款/取款/转账。
     * 金额是“分”，这里换算成元后交给 Service，精度校验（两位小数）仍在 Service 里执行。
     */
    @PostMapping("/transactions")
    public LegacyDtos.CreatedTransaction create(@RequestBody LegacyDtos.CreateTransactionRequest request,
                                                @RequestAttribute("userId") Long userId) {
        if (request == null || request.type() == null || request.type().isBlank()) {
            throw new BizException(400, "缺少交易类型");
        }
        long cents = request.amountCents() == null ? 0L : request.amountCents();
        if (cents <= 0) {
            throw new BizException(400, "请输入大于 0 的交易金额");
        }
        BigDecimal amount = BigDecimal.valueOf(cents, 2);
        Long accountId = parseId(request.accountId(), "账户");
        String requestId = blankToNull(request.requestId());
        String note = blankToNull(request.note());

        return switch (request.type()) {
            case LegacyMapper.TYPE_DEPOSIT -> {
                BalanceResult result = transactionService.deposit(accountId, amount, userId, requestId);
                yield created(LegacyMapper.TYPE_DEPOSIT, accountId, null,
                        null, result.transactionId(), amount, note, userId);
            }
            case LegacyMapper.TYPE_WITHDRAW -> {
                BalanceResult result = transactionService.withdraw(accountId, amount, userId, requestId);
                yield created(LegacyMapper.TYPE_WITHDRAW, accountId, null,
                        null, result.transactionId(), amount, note, userId);
            }
            case LegacyMapper.TYPE_TRANSFER_INTERNAL -> {
                String targetAccountNo = blankToNull(request.targetAccountNo());
                if (targetAccountNo == null) {
                    throw new BizException(400, "请输入收款账号");
                }
                TransferResult result = transactionService.transfer(
                        accountId, null, targetAccountNo, amount, userId, requestId, note);
                yield created(LegacyMapper.TYPE_TRANSFER_INTERNAL, accountId,
                        result.toAccountId(), targetAccountNo, result.outTransactionId(), amount, note, userId);
            }
            case LegacyMapper.TYPE_TRANSFER_EXTERNAL ->
                    throw new BizException(400, "跨行汇款暂未开放，演示环境仅支持行内转账");
            default -> throw new BizException(400, "不支持的交易类型：" + request.type());
        };
    }

    /* ==================== 内部工具 ==================== */

    /**
     * 把多个账户的流水合并成前端要的列表：按时间倒序，最多 limit 条。
     */
    private List<LegacyDtos.Transaction> collect(List<AccountVO> accounts, Long userId,
                                                 String role, int limit) {
        int size = clampLimit(limit);
        List<LegacyDtos.Transaction> merged = new ArrayList<>();
        for (AccountVO account : accounts) {
            PageResult<TransactionVO> page = transactionService.history(account.id(), 1, size, userId, role);
            for (TransactionVO tx : page.records()) {
                merged.add(LegacyMapper.toTransaction(tx, account.userId()));
            }
        }
        merged.sort(Comparator.comparing(LegacyDtos.Transaction::createdAt,
                Comparator.nullsLast(Comparator.naturalOrder())).reversed());
        return merged.size() > size ? new ArrayList<>(merged.subList(0, size)) : merged;
    }

    private LegacyDtos.CreatedTransaction created(String type, Long sourceAccountId, Long targetAccountId,
                                                  String targetAccountNo, Long transactionId,
                                                  BigDecimal amount, String note, Long userId) {
        String now = LegacyMapper.toIso(java.time.LocalDateTime.now());
        return new LegacyDtos.CreatedTransaction(new LegacyDtos.Transaction(
                "txn_" + transactionId,
                null,
                String.valueOf(userId),
                type,
                String.valueOf(sourceAccountId),
                targetAccountId == null ? null : String.valueOf(targetAccountId),
                targetAccountNo,
                null,
                LegacyMapper.toCents(amount),
                "SUCCESS",
                "APPROVE",
                0,
                List.of(),
                note == null ? defaultNote(type) : note,
                null,
                null,
                null,
                now,
                now,
                now
        ));
    }

    private static String defaultNote(String type) {
        return switch (type) {
            case LegacyMapper.TYPE_DEPOSIT -> "资金存入";
            case LegacyMapper.TYPE_WITHDRAW -> "资金取出";
            default -> "行内转账";
        };
    }

    /** 转入记正、转出记负，用于倒推余额和判断借贷方向 */
    private static long signedCents(TransactionVO tx) {
        long cents = LegacyMapper.toCents(tx.amount());
        return switch (tx.type() == null ? "" : tx.type()) {
            case "DEPOSIT", "TRANSFER_IN" -> cents;
            default -> -cents;
        };
    }

    private static int clampLimit(int limit) {
        if (limit <= 0) {
            return MAX_LIMIT;
        }
        return Math.min(limit, MAX_LIMIT);
    }

    private static void requireAdmin(String role) {
        if (!"ADMIN".equals(role)) {
            throw new BizException(403, "仅管理员可以执行该操作");
        }
    }

    private static Long parseId(String value, String label) {
        if (value == null || value.isBlank()) {
            throw new BizException(400, "请选择" + label);
        }
        try {
            return Long.valueOf(value.trim());
        } catch (NumberFormatException e) {
            throw new BizException(400, label + "编号不合法");
        }
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
