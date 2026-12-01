package com.bank.digital_bank.transaction;

import com.bank.digital_bank.common.BizException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

import java.util.Optional;

/**
 * 幂等服务：资金类接口的「重复提交只入账一次」。
 *
 * <p>处理流程：</p>
 * <ol>
 *   <li>请求带了 requestId 且之前已经成功处理过 → 直接把上次的响应回放给前端；</li>
 *   <li>没有处理过 → 正常执行转账/存取款，并在同一个事务里写入一条幂等记录；</li>
 *   <li>业务抛异常回滚 → 幂等记录一起回滚，不会出现「记了成功但钱没动」；</li>
 *   <li>两个请求几乎同时到达 → 后写入的那条撞唯一键，抛 409 让前端稍后重试（实际结果以先成功的那次为准）。</li>
 * </ol>
 *
 * <p>注意：Spring Boot 4 默认使用 Jackson 3（包名 tools.jackson），
 * 这里注入的 ObjectMapper 必须用 Jackson 3 的类型，否则容器里找不到 Bean。</p>
 */
@Slf4j
@Service
public class IdempotencyService {

    private final IdempotencyRecordRepository repository;
    private final ObjectMapper objectMapper;

    public IdempotencyService(IdempotencyRecordRepository repository, ObjectMapper objectMapper) {
        this.repository = repository;
        this.objectMapper = objectMapper;
    }

    /**
     * 查询是否已经处理过同一个请求。
     *
     * @param userId    当前登录用户，避免不同用户的 requestId 互相干扰
     * @param requestId 前端生成的幂等键，可以为空
     * @param type      响应类型
     */
    public <T> Optional<T> findReplay(Long userId, String requestId, Class<T> type) {
        if (isBlank(requestId)) {
            return Optional.empty();
        }
        return repository.findByIdemKey(buildKey(userId, requestId))
                .map(record -> readJson(record.getResponseJson(), type))
                .filter(java.util.Objects::nonNull);
    }

    /**
     * 记录本次成功的结果。必须和资金操作在同一个事务中调用。
     */
    public void remember(Long userId, String requestId, String api, Object result) {
        if (isBlank(requestId)) {
            return;
        }
        IdempotencyRecord record = new IdempotencyRecord();
        record.setIdemKey(buildKey(userId, requestId));
        record.setApi(api);
        record.setResponseJson(writeJson(result));
        try {
            repository.saveAndFlush(record);
        } catch (DataIntegrityViolationException e) {
            // 并发重复提交：唯一键冲突说明另一个线程已经抢到了这个 requestId
            throw new BizException(409, "该请求正在处理中，请勿重复提交");
        }
    }

    private String buildKey(Long userId, String requestId) {
        return userId + ":" + requestId;
    }

    private boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    private String writeJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (JacksonException e) {
            // 序列化失败不应该影响已经成功的资金操作，降级为不记录
            log.warn("幂等结果序列化失败，本次不记录", e);
            return "{}";
        }
    }

    private <T> T readJson(String json, Class<T> type) {
        try {
            return objectMapper.readValue(json, type);
        } catch (JacksonException e) {
            log.warn("幂等结果反序列化失败，按未处理过处理", e);
            return null;
        }
    }
}
