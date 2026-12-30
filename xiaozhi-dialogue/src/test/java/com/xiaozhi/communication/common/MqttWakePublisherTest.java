package com.xiaozhi.communication.common;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;

class MqttWakePublisherTest {
    @Test
    void wakeTopicTargetsOneDeviceAndCarriesOnlyNotificationId() {
        assertThat(MqttWakePublisher.topic("02:11:22:33:44:55")).isEqualTo("xiaozhi/02:11:22:33:44:55/wake");
        assertThat(new String(MqttWakePublisher.payload(42), StandardCharsets.UTF_8))
                .isEqualTo("{\"type\":\"wake\",\"id\":42}");
    }
}
