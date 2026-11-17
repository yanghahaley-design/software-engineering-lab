package com.bank.digital_bank.common;

import java.util.List;

/**
 * 分页返回结果。
 */
public record PageResult<T>(long total, int page, int size, List<T> records) {
}
