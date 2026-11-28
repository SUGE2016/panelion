package com.cloume.maps.model;

import com.zhouyou.http.model.ApiResult;

public class RestResponse<T> extends ApiResult<T> {
    private String message;
    private T result;

    @Override
    public String getMsg() {
        return message;
    }

    @Override
    public void setMsg(String message) {
        this.message = message;
    }

    @Override
    public T getData() {
        return result;
    }

    @Override
    public void setData(T result) {
        this.result = result;
    }
}

