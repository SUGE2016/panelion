package com.cloume.maps.flexibleKanban.handler;

/**
 * commitEvent 返回值。0 成功（含绑定关闭、客户端 handler）。
 */
public final class EventResult {

    private EventResult() {}

    public static final int OK = 0;
    /** 没有这条事件绑定 */
    public static final int BINDING_MISSING = -1;
    /** 绑定了，handler 不存在 */
    public static final int HANDLER_MISSING = -2;
    /** 绑定和 handler 都在，执行失败 */
    public static final int EXECUTE_FAILED = -3;
}
