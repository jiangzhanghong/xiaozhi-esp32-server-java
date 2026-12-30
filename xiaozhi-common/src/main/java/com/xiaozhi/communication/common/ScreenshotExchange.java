package com.xiaozhi.communication.common;

import com.xiaozhi.communication.ServerAddressProvider;
import com.xiaozhi.utils.JsonUtil;
import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.Base64;
import java.util.UUID;

/** 只在 Redis 中短暂保存截图。设备的上传票据与用户的查询编号相互独立。 */
@Component
@RequiredArgsConstructor
public class ScreenshotExchange {
    public static final String CHANNEL = "xiaozhi:screen";
    private static final String UPLOAD = CHANNEL + ":upload:";
    private static final Duration TTL = Duration.ofSeconds(60);
    private final StringRedisTemplate redis;
    private final ServerAddressProvider addresses;

    public record Capture(int owner, String deviceId, String url) {}

    public UUID request(int user, String deviceId) {
        UUID request = UUID.randomUUID();
        UUID ticket = UUID.randomUUID();
        if (!Boolean.TRUE.equals(redis.opsForValue().setIfAbsent(CHANNEL + ":busy:" + deviceId,
                "1", Duration.ofSeconds(5)))) {
            throw new IllegalArgumentException("请稍后再请求截图");
        }
        redis.opsForValue().set(UPLOAD + ticket, key(user, deviceId, request), TTL);
        String callback = addresses.getServerAddress() + "/api/device/screenshot-upload?ticket=" + ticket;
        redis.convertAndSend(CHANNEL, JsonUtil.toJson(new Capture(user, deviceId, callback)));
        return request;
    }

    public boolean upload(UUID ticket, byte[] jpeg) {
        String result = redis.opsForValue().getAndDelete(UPLOAD + ticket);
        if (result == null) {
            return false;
        }
        redis.opsForValue().set(result, Base64.getEncoder().encodeToString(jpeg), TTL);
        return true;
    }

    public byte[] read(int user, String deviceId, UUID request) {
        String data = redis.opsForValue().get(key(user, deviceId, request));
        return data == null ? null : Base64.getDecoder().decode(data);
    }

    private static String key(int user, String deviceId, UUID request) {
        return CHANNEL + ":result:" + user + ":" + deviceId + ":" + request;
    }
}
