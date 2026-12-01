package com.bank.digital_bank.account;

import com.bank.digital_bank.account.dto.AccountVO;
import com.bank.digital_bank.account.dto.FreezeRequest;
import com.bank.digital_bank.common.BizException;
import com.bank.digital_bank.common.Result;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 账户接口：开户、我的账户、账户详情、管理员冻结/解冻。
 */
@RestController
@RequestMapping("/api")
public class AccountController {

    private final AccountService accountService;

    public AccountController(AccountService accountService) {
        this.accountService = accountService;
    }

    @PostMapping("/accounts/open")
    public Result<AccountVO> open(@RequestAttribute("userId") Long userId) {
        return Result.success("开户成功", accountService.openAccount(userId));
    }

    @GetMapping("/accounts/my")
    public Result<List<AccountVO>> myAccounts(@RequestAttribute("userId") Long userId) {
        return Result.success(accountService.listByUser(userId));
    }

    @GetMapping("/accounts/{id}")
    public Result<AccountVO> detail(@PathVariable Long id,
                                    @RequestAttribute("userId") Long userId,
                                    @RequestAttribute("role") String role) {
        return Result.success(accountService.getAccount(id, userId, role));
    }

    @GetMapping("/admin/accounts")
    public Result<List<AccountVO>> allAccounts(@RequestAttribute("role") String role) {
        requireAdmin(role);
        return Result.success(accountService.listAll());
    }

    /**
     * 冻结账户，可以带一个原因：{"reason":"频繁大额转账"}
     */
    @PostMapping("/admin/accounts/{id}/freeze")
    public Result<AccountVO> freeze(@PathVariable Long id,
                                    @Valid @RequestBody(required = false) FreezeRequest request,
                                    @RequestAttribute("role") String role) {
        requireAdmin(role);
        String reason = request == null ? null : request.reason();
        return Result.success("账户已冻结", accountService.freeze(id, reason));
    }

    @PostMapping("/admin/accounts/{id}/unfreeze")
    public Result<AccountVO> unfreeze(@PathVariable Long id,
                                      @RequestAttribute("role") String role) {
        requireAdmin(role);
        return Result.success("账户已解冻", accountService.unfreeze(id));
    }

    private void requireAdmin(String role) {
        if (!"ADMIN".equals(role)) {
            throw new BizException(403, "只有管理员可以执行该操作");
        }
    }
}
