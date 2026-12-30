package com.xiaozhi.mcpserver;

import com.fasterxml.jackson.databind.node.IntNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.xiaozhi.common.web.CurrentUser;
import com.xiaozhi.message.service.MessageService;
import com.xiaozhi.utils.JsonUtil;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

class UsageMcpControllerTest {
    private final MessageService service = mock(MessageService.class);
    private final UsageMcpController controller = new UsageMcpController(service);

    @Test
    void listsAndCallsOnlyOwnUsage() {
        var id = IntNode.valueOf(42);
        var list = new UsageMcpController.Request("2.0", id, "tools/list", null);
        assertThat(controller.handle(list, "https://example.org").getStatusCode().value()).isEqualTo(403);
        assertThat(controller.handle(list, null).getBody()).startsWith("event: message\ndata: ")
                .contains("weekly_usage", "\"id\":42").endsWith("\n\n");
        ObjectNode params = JsonUtil.copy().createObjectNode().put("name", "weekly_usage");
        var call = new UsageMcpController.Request("2.0", id, "tools/call", params);
        params.putObject("arguments").put("userId", 88);
        assertThat(controller.handle(call, null).getBody()).contains("-32602");
        verifyNoInteractions(service);
        params.remove("arguments");
        try (var user = mockStatic(CurrentUser.class)) {
            user.when(CurrentUser::id).thenReturn(7);
            assertThat(controller.handle(call, null).getBody()).contains("content");
            verify(service).weeklyUsage(7);
        }
    }
}
