package com.xiaozhi.communication.common;

import com.xiaozhi.common.model.bo.DeviceBO;
import com.xiaozhi.communication.auth.DeviceAuthService;
import com.xiaozhi.device.model.DeviceNotification;
import com.xiaozhi.device.service.DeviceNotificationService;
import com.xiaozhi.dialogue.runtime.Persona;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.eclipse.paho.client.mqttv3.MqttException;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Optional;

@Slf4j
@Component
@RequiredArgsConstructor
public class DeviceNotificationDispatcher {
    private final DeviceNotificationService notifications;
    private final SessionManager sessions;
    private final DeviceRegistry registry;
    private final Optional<MqttWakePublisher> mqtt;
    private final DeviceAuthService auth;
    private long cursor;

    @Scheduled(fixedDelay = 1000)
    public void dispatch() {
        List<DeviceNotification> batch = notifications.due(cursor);
        for (DeviceNotification item : batch) {
            try {
                deliver(item);
            } catch (RuntimeException | MqttException e) {
                log.warn("处理设备播报失败，编号 {}", item.id(), e);
            }
        }
        // 按主键翻页，离线设备不会一直占住队首。
        cursor = batch.size() == 100 ? batch.getLast().id() : 0;
    }

    @Scheduled(fixedDelay = 60000)
    public void expire() {
        notifications.expire();
    }

    private void deliver(DeviceNotification item) throws MqttException {
        if (!auth.requiresDeviceToken(item.deviceId())) {
            return;
        }
        ChatSession session = sessions.getSessionByDeviceId(item.deviceId());
        if (session == null) {
            if (item.wakeAt() == null && mqtt.isPresent() && mqtt.get().available()
                    && registry.getInstance(item.deviceId()) == null && notifications.claimWake(item.id())) {
                mqtt.get().wake(item.deviceId(), item.id());
            }
            return;
        }
        DeviceBO device = session.getDevice();
        Persona persona = session.getPersona();
        if (device == null || !Integer.valueOf(item.userId()).equals(device.getUserId())
                || !item.deviceId().equals(device.getDeviceId()) || persona == null
                || !session.isHelloReceived() || !session.isAudioChannelOpen()
                || session.getDeviceState() != DeviceState.IDLE || session.getDialogueContext().isInFarewell()
                || session.getPlayer() == null || session.getPlayer().hasContent()) {
            return;
        }
        if (notifications.remove(item.id(), item.deviceId(), item.userId())) {
            session.markActive();
            persona.say(item.content());
            log.info("已提交设备播报，编号 {}", item.id());
        }
    }
}
