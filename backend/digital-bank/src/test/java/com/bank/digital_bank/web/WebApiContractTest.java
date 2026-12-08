package com.bank.digital_bank.web;

import com.bank.digital_bank.common.JwtUtil;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/**
 * 接口契约测试（MockMvc）：验证统一返回结构、鉴权拦截器和全局异常映射。
 *
 * <p>对应 docs/TEST.md 表 4-2 中“接口契约”一类的等价类：</p>
 * <ul>
 *   <li>IT-W01 不带 Token → 401；</li>
 *   <li>IT-W02 Token 非法 → 401；</li>
 *   <li>IT-W03 未知路径 → 404（之前被兜底分支吞成 500）；</li>
 *   <li>IT-W04 方法不支持 → 405；</li>
 *   <li>IT-W05 缺少必需参数 → 400；</li>
 *   <li>IT-W06 请求体校验失败（金额三位小数）→ 400；</li>
 *   <li>IT-W07 普通用户访问管理员接口 → 403。</li>
 * </ul>
 *
 * <p>断言同时检查 HTTP 状态码和响应体里的 code 字段，保证“统一 {code,message,data}”
 * 这条非功能需求真的成立，而不只是 Controller 里写了 Result。</p>
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class WebApiContractTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JwtUtil jwtUtil;

    private String userToken() {
        return "Bearer " + jwtUtil.generateToken(9001L, "contract_user", "USER");
    }

    private String adminToken() {
        return "Bearer " + jwtUtil.generateToken(9002L, "contract_admin", "ADMIN");
    }

    private String body(MvcResult result) throws Exception {
        return result.getResponse().getContentAsString(StandardCharsets.UTF_8);
    }

    @Test
    @DisplayName("IT-W01 不带 Token：401 且返回统一结构")
    void missingTokenShouldReturn401() throws Exception {
        MvcResult result = mockMvc.perform(get("/api/accounts/my")).andReturn();

        assertTrue(result.getResponse().getStatus() == 401);
        assertTrue(body(result).contains("\"code\":401"));
    }

    @Test
    @DisplayName("IT-W02 Token 非法：401")
    void invalidTokenShouldReturn401() throws Exception {
        MvcResult result = mockMvc.perform(get("/api/accounts/my")
                .header("Authorization", "Bearer not-a-jwt")).andReturn();

        assertTrue(result.getResponse().getStatus() == 401);
        assertTrue(body(result).contains("\"code\":401"));
    }

    @Test
    @DisplayName("IT-W03 未知路径：404（不能被兜底分支吞成 500）")
    void unknownPathShouldReturn404() throws Exception {
        MvcResult result = mockMvc.perform(get("/api/nope")
                .header("Authorization", userToken())).andReturn();

        assertTrue(result.getResponse().getStatus() == 404);
        assertTrue(body(result).contains("\"code\":404"));
    }

    @Test
    @DisplayName("IT-W04 方法不支持：405")
    void wrongMethodShouldReturn405() throws Exception {
        MvcResult result = mockMvc.perform(get("/api/transactions/deposit")
                .header("Authorization", userToken())).andReturn();

        assertTrue(result.getResponse().getStatus() == 405);
        assertTrue(body(result).contains("\"code\":405"));
    }

    @Test
    @DisplayName("IT-W05 参数类型不合法：400")
    void missingParameterShouldReturn400() throws Exception {
        // 不带 accountId 的 GET /api/transactions 已交给前端兼容层（params 条件区分），
        // 这里用“accountId 不是数字”覆盖参数转换失败 → 400 的分支。
        MvcResult result = mockMvc.perform(get("/api/transactions?accountId=abc")
                .header("Authorization", userToken())).andReturn();

        assertTrue(result.getResponse().getStatus() == 400);
        assertTrue(body(result).contains("\"code\":400"));
        assertTrue(body(result).contains("参数格式错误"));
    }

    @Test
    @DisplayName("IT-W06 金额三位小数：400（@Digits 校验生效）")
    void validationErrorShouldReturn400() throws Exception {
        MvcResult result = mockMvc.perform(post("/api/transactions/deposit")
                .header("Authorization", userToken())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"accountId\":1,\"amount\":100.005}")).andReturn();

        assertTrue(result.getResponse().getStatus() == 400);
        assertTrue(body(result).contains("\"code\":400"));
    }

    @Test
    @DisplayName("IT-W07 普通用户访问管理员接口：403")
    void nonAdminShouldReturn403() throws Exception {
        MvcResult result = mockMvc.perform(get("/api/admin/accounts")
                .header("Authorization", userToken())).andReturn();

        assertTrue(result.getResponse().getStatus() == 403);
        assertTrue(body(result).contains("\"code\":403"));
    }

    @Test
    @DisplayName("IT-W08 管理员访问管理员接口：不被拦截器误判为 401/403")
    void adminShouldPassInterceptor() throws Exception {
        MvcResult result = mockMvc.perform(get("/api/admin/accounts")
                .header("Authorization", adminToken())).andReturn();

        assertTrue(result.getResponse().getStatus() == 200);
        assertTrue(body(result).contains("\"code\":200"));
    }
}
