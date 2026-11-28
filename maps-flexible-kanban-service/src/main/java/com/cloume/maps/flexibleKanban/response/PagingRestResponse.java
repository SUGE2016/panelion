package com.cloume.maps.flexibleKanban.response;

import java.util.Collection;

/** Response envelope whose count is the total result count, not the page size. */
public class PagingRestResponse<T> extends RestResponse<Collection<T>> {
    private long count;
    private Object next;

    public PagingRestResponse() { }
    public PagingRestResponse(int code, String message, Collection<T> result) {
        super(code, message, result);
    }
    public static <T> PagingRestResponse<T> result(int code, String message, Collection<T> result, long count) {
        return new PagingRestResponse<>(code, message, result).setCount(count);
    }
    public static <T> PagingRestResponse<T> result(int code, String message, Collection<T> result) {
        return result(code, message, result, result == null ? 0 : result.size());
    }
    public static <T> PagingRestResponse<T> good(Collection<T> result, long count) {
        return result(0, "OK", result, count);
    }
    public static <T> PagingRestResponse<T> good(Collection<T> result) {
        return result(0, "OK", result);
    }
    public long getCount() { return count; }
    public PagingRestResponse<T> setCount(long count) { this.count = count; return this; }
    public Object getNext() { return next; }
    public PagingRestResponse<T> setNext(Object next) { this.next = next; return this; }
    public PagingRestResponse<T> setPaging(Object next, int count) {
        return setNext(next).setCount(count);
    }
}
