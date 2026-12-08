package com.bank.digital_bank.compat;

import com.bank.digital_bank.common.BizException;
import com.bank.digital_bank.compat.dto.LegacyDtos;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * 兼容层专用异常处理。
 *
 * <p>前端真实模式读的是 {@code payload.error.message}，而项目统一格式是 {@code {code,message,data}}，
 * 两者不兼容。这里只对 {@link LegacyApiController} 生效（{@code assignableTypes}），
 * 其它接口仍然走 {@code GlobalExceptionHandler}，互不影响。</p>
 *
 * <p>{@code @Order(HIGHEST_PRECEDENCE)} 保证本类先于全局处理器被匹配。</p>
 */
@Slf4j
@Order(Ordered.HIGHEST_PRECEDENCE)
@RestControllerAdvice(assignableTypes = LegacyApiController.class)
public class LegacyExceptionHandler {

    @ExceptionHandler(BizException.class)
    public ResponseEntity<LegacyDtos.ErrorResponse> handleBiz(BizException e) {
        return ResponseEntity.status(e.getCode())
                .body(new LegacyDtos.ErrorResponse(new LegacyDtos.Error(String.valueOf(e.getCode()), e.getMessage())));
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<LegacyDtos.ErrorResponse> handleBody(HttpMessageNotReadableException e) {
        return badRequest("请求参数格式错误");
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<LegacyDtos.ErrorResponse> handleOther(Exception e) {
        log.error("兼容层接口异常", e);
        return ResponseEntity.status(500)
                .body(new LegacyDtos.ErrorResponse(new LegacyDtos.Error("500", "服务器内部错误，请稍后再试")));
    }

    private ResponseEntity<LegacyDtos.ErrorResponse> badRequest(String message) {
        return ResponseEntity.badRequest()
                .body(new LegacyDtos.ErrorResponse(new LegacyDtos.Error("400", message)));
    }
}
