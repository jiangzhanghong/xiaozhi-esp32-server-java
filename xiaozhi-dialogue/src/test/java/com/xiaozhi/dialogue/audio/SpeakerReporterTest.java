package com.xiaozhi.dialogue.audio;

import com.xiaozhi.ai.stt.SpeakerRecognition;
import com.xiaozhi.common.model.bo.DeviceBO;
import com.xiaozhi.communication.auth.DeviceAuthService;
import com.xiaozhi.communication.common.ChatSession;
import com.xiaozhi.dialogue.runtime.DialogueContext;
import com.xiaozhi.dialogue.runtime.SpeechTurn;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;

import static org.mockito.Mockito.*;

class SpeakerReporterTest {
    @Test
    void consentAndDeviceAuthenticationAreRequired() {
        SpeakerRecognition recognition = mock(SpeakerRecognition.class);
        DeviceAuthService auth = mock(DeviceAuthService.class);
        var reporter = new SpeakerReporter(Optional.of(recognition), auth);
        var session = mock(ChatSession.class);
        DeviceBO device = new DeviceBO();
        device.setUserId(3);
        device.setDeviceId("02:11:22:33:44:55");
        when(session.getDevice()).thenReturn(device);
        when(session.isOpen()).thenReturn(true);
        SpeechTurn turn = new SpeechTurn(true);
        var context = mock(DialogueContext.class);
        when(session.getDialogueContext()).thenReturn(context);
        when(context.getSpeechTurn()).thenReturn(turn);

        reporter.report(session, new SpeechTurn(), List.of());
        reporter.report(session, turn, List.of());
        verifyNoInteractions(recognition);

        when(auth.requiresDeviceToken(device.getDeviceId())).thenReturn(true);
        when(recognition.identify(3, device.getDeviceId(), new byte[] {1, 2})).thenReturn(Optional.of("甲"));
        reporter.report(session, turn, List.of(new byte[] {1}, new byte[] {2}));
        verify(session, timeout(2000)).sendTextMessage(contains("\"name\":\"甲\""));
    }
}
