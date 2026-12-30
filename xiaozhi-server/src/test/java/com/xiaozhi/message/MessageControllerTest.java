package com.xiaozhi.message;

import com.xiaozhi.common.web.CurrentUser;
import com.xiaozhi.message.model.DailyUsage;
import com.xiaozhi.message.service.MessageService;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

class MessageControllerTest {
    @Test
    void metricsExportOnlyCurrentUsersAggregateCounts() {
        MessageService service = mock(MessageService.class);
        MessageController controller = new MessageController();
        ReflectionTestUtils.setField(controller, "messageService", service);
        when(service.weeklyUsage(7)).thenReturn(List.of(
                new DailyUsage(LocalDate.of(2026, 12, 29), 5, 2, 30L, 420L)));
        try (var user = mockStatic(CurrentUser.class)) {
            user.when(CurrentUser::id).thenReturn(7);
            assertThat(controller.metrics()).isEqualTo("""
                    xiaozhi_messages_today 5
                    xiaozhi_active_devices_today 2
                    xiaozhi_tokens_today 30
                    xiaozhi_first_token_seconds 0.42
                    """);
        }
    }

    @Test
    void metricsOmitMissingMeasurements() {
        MessageService service = mock(MessageService.class);
        MessageController controller = new MessageController();
        ReflectionTestUtils.setField(controller, "messageService", service);
        when(service.weeklyUsage(7)).thenReturn(List.of(
                new DailyUsage(LocalDate.of(2026, 12, 29), 0, 0, null, null)));
        try (var user = mockStatic(CurrentUser.class)) {
            user.when(CurrentUser::id).thenReturn(7);
            assertThat(controller.metrics()).isEqualTo("""
                    xiaozhi_messages_today 0
                    xiaozhi_active_devices_today 0
                    """);
        }
    }
}
