package com.bank.digital_bank.transaction;

import com.bank.digital_bank.common.PageResult;
import com.bank.digital_bank.common.Result;
import com.bank.digital_bank.transaction.dto.AmountRequest;
import com.bank.digital_bank.transaction.dto.BalanceResult;
import com.bank.digital_bank.transaction.dto.TransactionVO;
import com.bank.digital_bank.transaction.dto.TransferRequest;
import com.bank.digital_bank.transaction.dto.TransferResult;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 交易接口：存款、取款、转账、查询流水。
 * 资金类接口都支持 requestId 幂等键，重复提交只会入账一次。
 */
@RestController
@RequestMapping("/api/transactions")
public class TransactionController {

    private final TransactionService transactionService;

    public TransactionController(TransactionService transactionService) {
        this.transactionService = transactionService;
    }

    @PostMapping("/deposit")
    public Result<BalanceResult> deposit(@Valid @RequestBody AmountRequest request,
                                         @RequestAttribute("userId") Long userId) {
        BalanceResult result = transactionService.deposit(
                request.accountId(), request.amount(), userId, request.requestId());
        return Result.success("存款成功", result);
    }

    @PostMapping("/withdraw")
    public Result<BalanceResult> withdraw(@Valid @RequestBody AmountRequest request,
                                          @RequestAttribute("userId") Long userId) {
        BalanceResult result = transactionService.withdraw(
                request.accountId(), request.amount(), userId, request.requestId());
        return Result.success("取款成功", result);
    }

    @PostMapping("/transfer")
    public Result<TransferResult> transfer(@Valid @RequestBody TransferRequest request,
                                           @RequestAttribute("userId") Long userId) {
        TransferResult result = transactionService.transfer(
                request.fromAccountId(), request.toAccountId(), request.toAccountNo(),
                request.amount(), userId, request.requestId(), request.remark());
        return Result.success("转账成功", result);
    }

    /**
     * 示例：GET /api/transactions?accountId=1&page=1&size=10
     * 管理员可以查询任意账户的流水，普通用户只能查自己的。
     */
    /**
     * 带 accountId 时走这里（标准分页查询）。
     * 不带 accountId 的 GET /api/transactions 交给前端兼容层 LegacyApiController（params 条件区分，避免映射冲突）。
     */
    @GetMapping(params = "accountId")
    public Result<PageResult<TransactionVO>> history(
            @RequestParam Long accountId,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "10") int size,
            @RequestAttribute("userId") Long userId,
            @RequestAttribute("role") String role) {
        return Result.success(transactionService.history(accountId, page, size, userId, role));
    }
}
