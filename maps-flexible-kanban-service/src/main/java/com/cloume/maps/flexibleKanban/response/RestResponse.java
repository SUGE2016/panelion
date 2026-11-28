package com.cloume.maps.flexibleKanban.response;

/** JSON response envelope shared by the Kanban HTTP endpoints. */
public class RestResponse<T> {
    private int code;
    private String message;
    private T result;

    public RestResponse() { }
    public RestResponse(int code, String message, T result) {
        this.code = code;
        this.message = message;
        this.result = result;
    }
    public int getCode() { return code; }
    public void setCode(int code) { this.code = code; }
    public String getMessage() { return message; }
    public void setMessage(String message) { this.message = message; }
    public T getResult() { return result; }
    public void setResult(T result) { this.result = result; }
    public static <T> RestResponse<T> good(T result) {
        return result(0, "OK", result);
    }
    public static <T> RestResponse<T> result(int code, String message, T result) {
        return new RestResponse<>(code, message, result);
    }
    public static <T> RestResponse<T> bad(int code, String message, T result) {
        return result(code, message, result);
    }
    public static <T> RestResponse<T> bad(int code, String message) {
        return result(code, message, null);
    }
}
