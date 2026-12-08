package com.ai.aiwriting.novel.chat.tool;

import com.ai.aiwriting.novel.plot.service.PlotOutlineService;
import io.agentscope.core.agent.RuntimeContext;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

class NovelOutlineToolsTest {
    @Test
    void concurrentToolCallsRespectTheSharedScopeLimit() throws Exception {
        PlotOutlineService outlines = mock(PlotOutlineService.class);
        NovelOutlineTools tools = new NovelOutlineTools(null, outlines, JsonMapper.builder().build());
        NovelOutlineTools.Scope scope = new NovelOutlineTools.Scope(1L, 2L, 3L, null);
        RuntimeContext context = RuntimeContext.builder().put(NovelOutlineTools.Scope.class, scope).build();
        int concurrentCalls = 12;
        CyclicBarrier start = new CyclicBarrier(concurrentCalls);
        List<Callable<Void>> calls = new ArrayList<>();
        for (int i = 0; i < concurrentCalls; i++) {
            calls.add(() -> {
                start.await(5, TimeUnit.SECONDS);
                tools.read("4", null, context).block(Duration.ofSeconds(5));
                return null;
            });
        }

        ExecutorService executor = Executors.newFixedThreadPool(concurrentCalls);
        try {
            for (Future<Void> call : executor.invokeAll(calls, 10, TimeUnit.SECONDS)) {
                call.get();
            }
        } finally {
            executor.shutdownNow();
        }

        verify(outlines, times(2)).readCurrent(1L, 2L, 4L, null);
        assertFalse(scope.canLookup());
    }
}
