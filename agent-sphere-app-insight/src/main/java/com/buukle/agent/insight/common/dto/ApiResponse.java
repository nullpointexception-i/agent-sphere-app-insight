package com.buukle.agent.insight.common.dto;

import java.io.Serializable;

/** Uniform API envelope. Controllers must not return raw lists or maps. */
public record ApiResponse<T>(int code, String message, T data) implements Serializable {

    public static final int CODE_OK = 0;

    public static <T> ApiResponse<T> ok(T data) {
        return new ApiResponse<>(CODE_OK, "ok", data);
    }

    public static <T> ApiResponse<T> error(int code, String message) {
        return new ApiResponse<>(code, message, null);
    }
}
