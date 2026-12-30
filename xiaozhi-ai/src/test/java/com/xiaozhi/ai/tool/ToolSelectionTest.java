package com.xiaozhi.ai.tool;

import org.junit.jupiter.api.Test;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.definition.DefaultToolDefinition;
import java.util.stream.IntStream;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

class ToolSelectionTest {
    @Test
    void ranksWithinSessionAndKeepsSmallSetsIntact() {
        var tools = IntStream.range(0, 100).mapToObj(i -> {
            var tool = mock(ToolCallback.class);
            when(tool.getToolDefinition()).thenReturn(DefaultToolDefinition.builder()
                    .name("tool_" + i).description(i == 99 ? "查询天气" : "音乐")
                    .inputSchema("{}").build());
            return tool;
        }).toList();
        assertThat(ToolSelection.select(tools, "今天天气如何")).hasSize(64)
                .startsWith(tools.getLast()).isSubsetOf(tools);
        var small = tools.subList(0, 10);
        assertThat(ToolSelection.select(small, "天气")).isSameAs(small);
    }

    @Test
    void onlyOngoingCallTriggersPrompt() throws Exception {
        var registry = new ToolCallActivityRegistry();
        Runnable skipped = mock(Runnable.class);
        registry.onSlowCall("short", skipped);
        registry.begin("short");
        registry.end("short");
        var watch = registry.onSlowCall("cancel", skipped);
        registry.begin("cancel");
        watch.dispose();
        var fired = new CountDownLatch(1);
        registry.onSlowCall("long", fired::countDown);
        registry.begin("long");
        assertThat(fired.await(6, TimeUnit.SECONDS)).isTrue();
        verifyNoInteractions(skipped);
    }
}
