package com.xiaozhi.communication.common;

import com.xiaozhi.common.model.bo.DeviceBO;
import com.xiaozhi.communication.auth.DeviceAuthService;
import com.xiaozhi.device.model.DeviceNotification;
import com.xiaozhi.device.service.DeviceNotificationService;
import com.xiaozhi.dialogue.llm.tool.function.ReminderFunction;
import com.xiaozhi.dialogue.playback.Player;
import com.xiaozhi.dialogue.playback.PlaybackResult;
import com.xiaozhi.dialogue.playback.Synthesizer;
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
import java.util.concurrent.CompletableFuture;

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
    private final Synthesizer synth = mock(Synthesizer.class);
    private final DeviceBO device = new DeviceBO();
    private final DeviceAuthService auth = mock(DeviceAuthService.class);
    private final DeviceNotificationDispatcher dispatcher =
            new DeviceNotificationDispatcher(notifications, sessions, registry, Optional.of(mqtt), auth);

    @BeforeEach
    void setup() {
        when(auth.hasDeviceKey(MAC)).thenReturn(true);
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
        when(session.isDeviceVerified()).thenReturn(true);
        when(persona.getSynthesizer()).thenReturn(synth);
    }

    @Test
    void bypassedDeviceAuthenticationPreventsDelivery() {
        when(auth.hasDeviceKey(MAC)).thenReturn(false);
        dispatcher.dispatch();
        verifyNoInteractions(synth, mqtt);
        verify(notifications, never()).claim(anyLong(), anyString());
    }

    @Test
    void onlyWinnerSubmitsSpeech() {
        var result = new CompletableFuture<PlaybackResult>();
        when(synth.notifyDevice("喝水")).thenReturn(result);
        when(notifications.claim(eq(1L), anyString())).thenReturn(true, false);
        dispatcher.dispatch();
        dispatcher.dispatch();
        verify(synth).notifyDevice("喝水");
        verify(notifications, never()).complete(anyLong(), anyString());
        result.complete(PlaybackResult.COMPLETED);
        verify(notifications, timeout(2000)).complete(eq(1L), anyString());
    }

    @Test
    void unverifiedSessionCannotReceiveOrCreateReminders() {
        when(session.isDeviceVerified()).thenReturn(false);
        dispatcher.dispatch();
        verify(notifications, never()).claim(anyLong(), anyString());
        when(sessions.getSession("current")).thenReturn(session);
        var tool = new ReminderFunction(sessions, notifications).getFunctionCallTool(null);
        tool.call("{\"time\":\"2099-12-01T08:00:00\",\"text\":\"喝水\"}", new ToolContext(Map.of("sessionId", "current")));
        verify(notifications, never()).enqueue(anyString(), anyInt(), anyString(), any());
    }

    @Test
    void synthesisFailureLeavesMessageForRetry() {
        when(synth.notifyDevice("喝水")).thenReturn(CompletableFuture.completedFuture(PlaybackResult.FAILED));
        when(notifications.claim(eq(1L), anyString())).thenReturn(true);
        dispatcher.dispatch();
        verify(notifications, timeout(2000)).retry(eq(1L), anyString());
        verify(notifications, never()).complete(anyLong(), anyString());
    }

    @Test
    void disconnectBeforeCompletionKeepsNotificationForRetry() {
        var result = new CompletableFuture<PlaybackResult>();
        when(synth.notifyDevice("喝水")).thenReturn(result);
        when(notifications.claim(eq(1L), anyString())).thenReturn(true);
        dispatcher.dispatch();
        when(session.isAudioChannelOpen()).thenReturn(false);
        result.complete(PlaybackResult.STOPPED);
        verify(notifications, timeout(2000)).retry(eq(1L), anyString());
        verify(notifications, never()).complete(anyLong(), anyString());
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
        verify(notifications, never()).claim(anyLong(), anyString());
        verifyNoInteractions(synth, mqtt);
    }

    @Test
    void offlineWakesOnceAndLeavesMessagePending() throws Exception {
        when(sessions.getSessionByDeviceId(MAC)).thenReturn(null);
        when(mqtt.available()).thenReturn(true);
        when(registry.getInstance(MAC)).thenReturn("other-instance", null, null);
        when(notifications.claimWake(1)).thenReturn(true, false);
        var ack = new CompletableFuture<Void>();
        when(mqtt.wake(MAC, 1)).thenReturn(ack);
        dispatcher.dispatch();
        dispatcher.dispatch();
        dispatcher.dispatch();
        verify(mqtt).wake(MAC, 1);
        verify(notifications, never()).confirmWake(1);
        ack.complete(null);
        verify(notifications, timeout(2000)).confirmWake(1);
        verify(notifications, never()).claim(anyLong(), anyString());
    }

    @Test
    void failedPublicationIsNotConfirmedAndCanBeRetried() throws Exception {
        when(sessions.getSessionByDeviceId(MAC)).thenReturn(null);
        when(mqtt.available()).thenReturn(true);
        when(notifications.claimWake(1)).thenReturn(true, false, true);
        when(mqtt.wake(MAC, 1)).thenReturn(CompletableFuture.failedFuture(new IllegalStateException("offline")))
                .thenReturn(CompletableFuture.completedFuture(null));
        dispatcher.dispatch();
        dispatcher.dispatch();
        verify(notifications, never()).confirmWake(1);
        dispatcher.dispatch();
        verify(mqtt, times(2)).wake(MAC, 1);
        verify(notifications, timeout(2000)).confirmWake(1);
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
