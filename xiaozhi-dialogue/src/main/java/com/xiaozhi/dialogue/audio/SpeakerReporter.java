package com.xiaozhi.dialogue.audio;

import com.xiaozhi.ai.stt.SpeakerRecognition;
import com.xiaozhi.common.model.bo.DeviceBO;
import com.xiaozhi.communication.auth.DeviceAuthService;
import com.xiaozhi.communication.common.ChatSession;
import com.xiaozhi.dialogue.runtime.SpeechTurn;
import com.xiaozhi.utils.JsonUtil;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.io.ByteArrayOutputStream;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@Slf4j
@Component
@RequiredArgsConstructor
public class SpeakerReporter {
    private final Optional<SpeakerRecognition> recognition;
    private final DeviceAuthService auth;

    /** 只回传给本轮设备，不写入对话历史，也不提供给模型或工具。 */
    public void report(ChatSession session, SpeechTurn turn, List<byte[]> frames) {
        DeviceBO device = session.getDevice();
        if (!turn.hasSpeakerConsent() || recognition.isEmpty() || device == null || device.getUserId() == null
                || !auth.requiresDeviceToken(device.getDeviceId())) {
            return;
        }
        Thread.startVirtualThread(() -> {
            try {
                var audio = new ByteArrayOutputStream();
                for (byte[] frame : frames) {
                    if (frame.length > SpeakerRecognition.MAX_BYTES - audio.size()) {
                        break;
                    }
                    audio.writeBytes(frame);
                }
                String name = recognition.get().identify(device.getUserId(), device.getDeviceId(), audio.toByteArray())
                    .orElse("");
                if (session.isOpen() && session.getDevice() == device && session.getDialogueContext().getSpeechTurn() == turn) {
                    session.sendTextMessage(JsonUtil.toJson(Map.of("type", "speaker", "name", name)));
                }
            } catch (RuntimeException e) {
                log.warn("本轮声纹识别失败", e);
            }
        });
    }
}
