package com.bank.digital_bank.compat;

import com.bank.digital_bank.account.Account;
import com.bank.digital_bank.account.AccountRepository;
import com.bank.digital_bank.common.JwtUtil;
import com.bank.digital_bank.user.User;
import com.bank.digital_bank.user.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/**
 * 前端兼容层（BFF）契约测试。
 *
 * <p>验证 {@link LegacyApiController} 返回的字段名、金额单位（分）和错误结构
 * 与 frontend/app.js 的期望一致：</p>
 * <ul>
 *   <li>IT-L01 登录成功返回 token 和 CUSTOMER 角色；</li>
 *   <li>IT-L02 密码错误返回 401，且错误体是 {error:{code,message}}；</li>
 *   <li>IT-L03 账户列表金额换算成分、状态是 ACTIVE；</li>
 *   <li>IT-L04 统一交易入口存款成功，金额仍以分返回；</li>
 *   <li>IT-L05 转账收款账号不存在返回 400 业务错误；</li>
 *   <li>IT-L06 余额明细返回借贷方向与变动后余额；</li>
 *   <li>IT-L07 未登录访问兼容层接口返回 401。</li>
 * </ul>
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class LegacyApiContractTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private AccountRepository accountRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private JwtUtil jwtUtil;

    private Long userId;
    private Long accountId;

    @BeforeEach
    void setUp() {
        User user = new User();
        user.setUsername("legacy_demo");
        user.setPassword(passwordEncoder.encode("Bank@2026"));
        user.setRealName("林知夏");
        user.setRole("USER");
        userRepository.save(user);

        Account account = new Account();
        account.setAccountNo("622288001000011");
        account.setBalance(new BigDecimal("10000.00"));
        account.setStatus(0);
        account.setUser(user);
        accountRepository.save(account);

        userId = user.getId();
        accountId = account.getId();
    }

    private String token() {
        return "Bearer " + jwtUtil.generateToken(userId, "legacy_demo", "USER");
    }

    private String body(MvcResult result) throws Exception {
        return result.getResponse().getContentAsString(StandardCharsets.UTF_8);
    }

    @Test
    @DisplayName("IT-L01 登录成功：返回 token 与 CUSTOMER 角色")
    void loginShouldReturnToken() throws Exception {
        MvcResult result = mockMvc.perform(post("/api/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"legacy_demo\",\"password\":\"Bank@2026\"}"))
                .andReturn();

        String json = body(result);
        assertEquals(200, result.getResponse().getStatus());
        assertTrue(json.contains("\"token\":\""));
        assertTrue(json.contains("\"role\":\"CUSTOMER\""));
        assertTrue(json.contains("\"displayName\":\"林知夏\""));
        assertTrue(json.contains("\"customerNo\":\"C"));
    }

    @Test
    @DisplayName("IT-L02 密码错误：401 且错误体为 {error:{code,message}}")
    void wrongPasswordShouldReturnErrorShape() throws Exception {
        MvcResult result = mockMvc.perform(post("/api/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"legacy_demo\",\"password\":\"wrong-pass\"}"))
                .andReturn();

        String json = body(result);
        assertEquals(401, result.getResponse().getStatus());
        assertTrue(json.contains("\"error\":{"));
        assertTrue(json.contains("\"code\":\"401\""));
        assertTrue(json.contains("用户名或密码错误"));
        assertFalse(json.contains("\"data\":"));
    }

    @Test
    @DisplayName("IT-L03 账户列表：金额以分返回，状态为 ACTIVE")
    void accountsShouldUseCents() throws Exception {
        MvcResult result = mockMvc.perform(get("/api/accounts").header("Authorization", token())).andReturn();

        String json = body(result);
        assertEquals(200, result.getResponse().getStatus());
        assertTrue(json.contains("\"accounts\":["));
        assertTrue(json.contains("\"balanceCents\":1000000"));
        assertTrue(json.contains("\"availableBalanceCents\":1000000"));
        assertTrue(json.contains("\"status\":\"ACTIVE\""));
        assertTrue(json.contains("\"accountNo\":\"622288001000011\""));
    }

    @Test
    @DisplayName("IT-L04 统一交易入口：存款 123.45 元后金额仍以分返回")
    void depositThroughUnifiedEntryShouldSucceed() throws Exception {
        String payload = "{\"requestId\":\"legacy-deposit-1\",\"type\":\"DEPOSIT\",\"accountId\":\""
                + accountId + "\",\"amountCents\":12345,\"note\":\"工资入账\"}";

        MvcResult result = mockMvc.perform(post("/api/transactions")
                        .header("Authorization", token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload))
                .andReturn();

        String json = body(result);
        assertEquals(200, result.getResponse().getStatus());
        assertTrue(json.contains("\"transaction\":{"));
        assertTrue(json.contains("\"amountCents\":12345"));
        assertTrue(json.contains("\"status\":\"SUCCESS\""));
        assertTrue(json.contains("\"note\":\"工资入账\""));

        MvcResult accounts = mockMvc.perform(get("/api/accounts").header("Authorization", token())).andReturn();
        assertTrue(body(accounts).contains("\"balanceCents\":1012345"));
    }

    @Test
    @DisplayName("IT-L05 转账：收款账号不存在返回 404 业务错误")
    void transferToUnknownAccountShouldReturn400() throws Exception {
        String payload = "{\"requestId\":\"legacy-transfer-1\",\"type\":\"TRANSFER_INTERNAL\",\"accountId\":\""
                + accountId + "\",\"amountCents\":10000,\"targetAccountNo\":\"6222999999999999\"}";

        MvcResult result = mockMvc.perform(post("/api/transactions")
                        .header("Authorization", token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload))
                .andReturn();

        String json = body(result);
        assertEquals(404, result.getResponse().getStatus());
        assertTrue(json.contains("\"error\":{"));
        assertTrue(json.contains("收款账号不存在"));
    }

    @Test
    @DisplayName("IT-L06 余额明细：返回借贷方向与变动后余额")
    void ledgerShouldReturnDirectionAndBalance() throws Exception {
        mockMvc.perform(post("/api/transactions")
                        .header("Authorization", token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"type\":\"DEPOSIT\",\"accountId\":\"" + accountId
                                + "\",\"amountCents\":50000,\"note\":\"测试入账\"}"))
                .andReturn();

        MvcResult result = mockMvc.perform(get("/api/ledger").header("Authorization", token())).andReturn();

        String json = body(result);
        assertEquals(200, result.getResponse().getStatus());
        assertTrue(json.contains("\"entries\":["));
        assertTrue(json.contains("\"direction\":\"CREDIT\""));
        assertTrue(json.contains("\"amountCents\":50000"));
        // 存入 500 元后余额应为 10500 元 = 1050000 分
        assertTrue(json.contains("\"balanceAfterCents\":1050000"));
    }

    @Test
    @DisplayName("IT-L07 未登录访问兼容层接口：401")
    void missingTokenShouldReturn401() throws Exception {
        MvcResult result = mockMvc.perform(get("/api/accounts")).andReturn();

        assertEquals(401, result.getResponse().getStatus());
    }
}
