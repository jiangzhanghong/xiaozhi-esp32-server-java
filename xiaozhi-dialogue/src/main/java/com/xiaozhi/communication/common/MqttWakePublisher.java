package com.xiaozhi.communication.common;

import jakarta.annotation.PreDestroy;
import lombok.extern.slf4j.Slf4j;
import org.eclipse.paho.client.mqttv3.IMqttActionListener;
import org.eclipse.paho.client.mqttv3.IMqttToken;
import org.eclipse.paho.client.mqttv3.MqttAsyncClient;
import org.eclipse.paho.client.mqttv3.MqttConnectOptions;
import org.eclipse.paho.client.mqttv3.MqttException;
import org.eclipse.paho.client.mqttv3.persist.MemoryPersistence;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.util.concurrent.CompletableFuture;

/** MQTT 仅通知设备建连，正文始终由在线会话经原有 TTS 通道发送。 */
@Slf4j
@Component
@ConditionalOnProperty("xiaozhi.mqtt.broker")
public class MqttWakePublisher {
    private final MqttAsyncClient client;
    private final MqttConnectOptions options = new MqttConnectOptions();

    public MqttWakePublisher(@Value("${xiaozhi.mqtt.broker}") String broker,
                             @Value("${xiaozhi.mqtt.username:}") String username,
                             @Value("${xiaozhi.mqtt.password:}") String password) throws MqttException {
        client = new MqttAsyncClient(broker, MqttAsyncClient.generateClientId(), new MemoryPersistence());
        options.setKeepAliveInterval(30);
        options.setConnectionTimeout(5);
        options.setMaxInflight(100);
        if (!username.isBlank()) {
            options.setUserName(username);
            options.setPassword(password.toCharArray());
        }
    }

    /** 也覆盖初次启动时代理尚未就绪的场景。 */
    @Scheduled(fixedDelay = 15000)
    public void connect() {
        if (client.isConnected()) {
            return;
        }
        try {
            client.connect(options, null, new IMqttActionListener() {
                public void onSuccess(IMqttToken token) {
                    log.info("MQTT 唤醒通道已连接");
                }

                public void onFailure(IMqttToken token, Throwable error) {
                    log.warn("MQTT 唤醒通道连接失败，稍后重试", error);
                }
            });
        } catch (MqttException e) {
            log.warn("无法发起 MQTT 连接", e);
        }
    }

    public boolean available() {
        return client.isConnected();
    }

    public CompletableFuture<Void> wake(String deviceId, long id) throws MqttException {
        var ack = new CompletableFuture<Void>();
        client.publish(topic(deviceId), payload(id), 1, false, null, new IMqttActionListener() {
            public void onSuccess(IMqttToken token) {
                ack.complete(null);
            }

            public void onFailure(IMqttToken token, Throwable error) {
                ack.completeExceptionally(error);
            }
        });
        return ack;
    }

    static String topic(String deviceId) {
        return "xiaozhi/" + deviceId + "/wake";
    }

    static byte[] payload(long id) {
        return ("{\"type\":\"wake\",\"id\":" + id + "}").getBytes(StandardCharsets.UTF_8);
    }

    @PreDestroy
    public void close() throws MqttException {
        try {
            if (client.isConnected()) {
                client.disconnect().waitForCompletion(2000);
            }
        } finally {
            client.close(true);
        }
    }
}
