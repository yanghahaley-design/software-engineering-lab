package com.bank.digital_bank.common;

import lombok.Data;

/**
 * 统一响应结果。
 * 所有接口都返回 {code, message, data} 三段，前端只需判断 code 即可。
 */
@Data
public class Result<T> {

    /** 200 表示成功，其余表示失败 */
    private int code;

    /** 提示信息 */
    private String message;

    /** 业务数据，失败时一般为 null */
    private T data;

    public Result() {
    }

    public Result(int code, String message, T data) {
        this.code = code;
        this.message = message;
        this.data = data;
    }

    public static <T> Result<T> success(T data) {
        return new Result<>(200, "操作成功", data);
    }

    public static <T> Result<T> success(String message, T data) {
        return new Result<>(200, message, data);
    }

    public static <T> Result<T> fail(int code, String message) {
        return new Result<>(code, message, null);
    }
}
