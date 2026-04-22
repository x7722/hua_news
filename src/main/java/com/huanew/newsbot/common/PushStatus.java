package com.huanew.newsbot.common;

/**
 * 事件推送状态枚举。
 * 该状态帮助我们判断一条事件是否已经推送过，是否失败过，是否还需要重试。
 */
public enum PushStatus {
    /** 事件刚创建，尚未进入推送判断。 */
    NEW,
    /** 已满足推送条件，等待推送。 */
    READY,
    /** 已成功推送。 */
    PUSHED,
    /** 推送失败，后续可视情况重试。 */
    FAILED,
    /** 被规则判定为跳过，不参与本轮推送。 */
    SKIPPED
}
