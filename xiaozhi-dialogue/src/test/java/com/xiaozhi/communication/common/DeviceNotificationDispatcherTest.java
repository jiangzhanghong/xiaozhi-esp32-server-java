package com.xiaozhi.communication.common;

import com.xiaozhi.common.model.bo.DeviceBO;
import com.xiaozhi.communication.auth.DeviceAuthService;
import com.xiaozhi.device.model.DeviceNotification;
import com.xiaozhi.device.service.DeviceNotificationService;
import com.xiaozhi.dialogue.llm.tool.function.ReminderFunction;
import com.xiaozhi.dialogue.playback.Player;
import com.xiaozhi.dialogue.runtime.DialogueContext;
import com.xiaozhi.dialogue.runtime.Persona;
import com.xiaozhi.utils.DateUtils;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.model.ToolContext;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

class DeviceNotificationDispatcherTest {
    private static final String MAC = "02:13:14:15:16:17";
    private final DeviceNotificationService notifications = mock(DeviceNotificationService.class);
    private final SessionManager sessions = mock(SessionManager.class);
    private final ChatSession session = mock(ChatSession.class);
    private final DeviceRegistry registry = mock(DeviceRegistry.class);
    private final MqttWakePublisher mqtt = mock(MqttWakePublisher.class);
    private final Persona persona = mock(Persona.class);
    private final DeviceBO device = new DeviceBO();
    private final DeviceAuthService auth = mock(DeviceAuthService.class);
    private final DeviceNotificationDispatcher dispatcher =
            new DeviceNotificationDispatcher(notifications, sessions, registry, Optional.of(mqtt), auth);

    @BeforeEach
    void setup() {
        when(auth.requiresDeviceToken(MAC)).thenReturn(true);
        device.setDeviceId(MAC);
        device.setUserId(7);
        when(notifications.due(0)).thenReturn(List.of(new DeviceNotification(1, MAC, 7, "喝水", DateUtils.now(), null)));
        when(sessions.getSessionByDeviceId(MAC)).thenReturn(session);
        when(session.getDevice()).thenReturn(device);
        when(session.isHelloReceived()).thenReturn(true);
        when(session.isAudioChannelOpen()).thenReturn(true);
        when(session.getDeviceState()).thenReturn(DeviceState.IDLE);
        when(session.getDialogueContext()).thenReturn(mock(DialogueContext.class));
        when(session.getPlayer()).thenReturn(mock(Player.class));
        when(session.getPersona()).thenReturn(persona);
    }

    @Test
    void bypassedDeviceAuthenticationPreventsDelivery() {
        when(auth.requiresDeviceToken(MAC)).thenReturn(false);
        dispatcher.dispatch();
        verifyNoInteractions(persona, mqtt);
        verify(notifications, never()).remove(anyLong(), anyString(), anyInt());
    }

    @Test
    void onlyWinnerSubmitsSpeech() {
        when(notifications.remove(1, MAC, 7)).thenReturn(true, false);
        dispatcher.dispatch();
        dispatcher.dispatch();
        verify(persona).say("喝水");
    }

    @Test
    void waitsForIdleHandshakeAndMatchingOwner() {
        when(session.isHelloReceived()).thenReturn(false, true);
        dispatcher.dispatch();
        when(session.getDeviceState()).thenReturn(DeviceState.THINKING);
        dispatcher.dispatch();
        device.setUserId(8);
        when(session.getDeviceState()).thenReturn(DeviceState.IDLE);
        dispatcher.dispatch();
        verify(notifications, never()).remove(anyLong(), anyString(), anyInt());
        verifyNoInteractions(persona, mqtt);
    }

    @Test
    void offlineWakesOnceAndLeavesMessagePending() throws Exception {
        when(sessions.getSessionByDeviceId(MAC)).thenReturn(null);
        when(mqtt.available()).thenReturn(true);
        when(registry.getInstance(MAC)).thenReturn("other-instance", null, null);
        when(notifications.claimWake(1)).thenReturn(true, false);
        dispatcher.dispatch();
        dispatcher.dispatch();
        dispatcher.dispatch();
        verify(mqtt).wake(MAC, 1);
        verify(notifications, never()).remove(anyLong(), anyString(), anyInt());
    }

    @Test
    void reminderUsesSessionOwnerAndRejectsMalformedTime() {
        when(sessions.getSession("current")).thenReturn(session);
        var tool = new ReminderFunction(sessions, notifications).getFunctionCallTool(null);
        var context = new ToolContext(Map.of("sessionId", "current"));
        assertThat(tool.call("{\"time\":\"later\"}", context)).contains("无法识别");
        when(notifications.enqueue(MAC, 7, "喝水", LocalDateTime.parse("2099-12-01T08:00:00"))).thenReturn(true);
        assertThat(tool.call("{\"time\":\"2099-12-01T08:00:00\",\"text\":\"喝水\",\"userId\":\"8\"}", context))
                .contains("已在本设备设置");
    }
}
