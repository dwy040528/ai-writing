package com.ai.aiwriting.novel.chat.pojo.vo;

/**
 * 单轮对话内部流转的事件。状态和正文增量可映射为 SSE，
 * 最终正文事件由对话服务消费，用于校验、保存和补发尚未输出的正文。
 */
public record ChatEvent(Type type, String value) {
    public enum Type { STATUS, DELTA, FINAL }
}
