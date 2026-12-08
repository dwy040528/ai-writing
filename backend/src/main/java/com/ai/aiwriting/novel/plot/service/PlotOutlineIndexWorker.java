package com.ai.aiwriting.novel.plot.service;

import com.ai.aiwriting.ai.api.AiModelOption;
import com.ai.aiwriting.common.exception.BizException;
import com.ai.aiwriting.common.exception.CommonErrorCode;
import com.ai.aiwriting.novel.common.exception.PlotErrorCode;
import com.ai.aiwriting.novel.plot.mapper.PlotOutlineIndexTaskMapper;
import com.ai.aiwriting.novel.plot.pojo.po.PlotOutlineIndexTask;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.UUID;

/** 使用任务记录的供应商和嵌入模型执行索引，失败后按原选择重试。 */
@Component
@RequiredArgsConstructor
public class PlotOutlineIndexWorker {
    private static final Logger LOGGER = LoggerFactory.getLogger(PlotOutlineIndexWorker.class);
    private final PlotOutlineIndexTaskMapper tasks;
    private final PlotOutlineIndexService index;

    @Scheduled(fixedDelay = 1_000, initialDelay = 1_000)
    public void processNext() {
        LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
        PlotOutlineIndexTask task = tasks.findDue(now);
        if (task == null) return;

        String token = UUID.randomUUID().toString();
        if (tasks.claim(task, token, now, now.plusMinutes(10)) != 1) return;

        try {
            index.index(task.userId(), task.novelId(), task.outlineId(), task.outlineVersion(),
                    new AiModelOption(task.embeddingProvider(), task.embeddingModel()));
        } catch (RuntimeException failure) {
            if (!obsolete(failure)) {
                retry(task, token, failure);
                return;
            }
        }
        tasks.complete(task, token);
    }

    private boolean obsolete(RuntimeException failure) {
        return failure instanceof BizException business
                && (business.getErrorCode() == PlotErrorCode.OUTLINE_CHANGED
                    || business.getErrorCode() == CommonErrorCode.NOT_FOUND);
    }

    private void retry(PlotOutlineIndexTask task, String token, RuntimeException failure) {
        long delay = Math.min(300, 5L << Math.min(task.attemptCount(), 6));
        LocalDateTime retryAt = LocalDateTime.now(ZoneOffset.UTC).plusSeconds(delay);
        if (tasks.retry(task, token, retryAt) == 1) {
            Object reason = failure instanceof BizException business
                    ? business.getErrorCode().getCode() : failure.getClass().getSimpleName();
            LOGGER.warn("Outline indexing will retry. outlineId={}, version={}, delaySeconds={}, reason={}",
                    task.outlineId(), task.outlineVersion(), delay, reason);
        }
    }
}
