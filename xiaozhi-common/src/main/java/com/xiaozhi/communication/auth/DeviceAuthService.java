package com.xiaozhi.communication.auth;

import com.xiaozhi.common.model.bo.DeviceBO;
import com.xiaozhi.utils.DateUtils;
import com.xiaozhi.utils.HmacSha256;
import com.xiaozhi.utils.HmacSha256.Encoding;
import jakarta.annotation.PostConstruct;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.net.URLDecoder;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.Base64;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import lombok.extern.slf4j.Slf4j;

/**
 * 设备接入 token 的签发与校验（HMAC-SHA256，无状态）。
 *
 * 设备 token：OTA 下发，格式 {@code base64url(hmac(deviceId|ts)).ts}，握手时用明文 deviceId 重签比对。
 * 视觉 token：MCP initialize 下发，格式 {@code base64url(sessionId|deviceId|exp).base64url(hmac(payload))}，
 * 设备调用视觉接口时原样回显，服务端签发与校验闭环，不依赖 enabled 开关。
 */
@Slf4j
@Component
public class DeviceAuthService {

    @Value("${xiaozhi.device-auth.secret:}")
    private String secret;

    @Value("${xiaozhi.device-auth.expire-seconds:2592000}")
    private long expireSeconds;

    @Value("${xiaozhi.device-auth.allowed-devices:}")
    private String allowedDevicesConfig;

    @Value("${xiaozhi.device-auth.key-hashes:}")
    private String keyHashesConfig;

    private final Map<String, byte[]> keyHashes = new HashMap<>();
    private Set<String> allowedDevices = Set.of();

    /** 视觉 token 必须始终可签发；未配置 secret 时退化为进程内随机密钥 */
    private String visionSecret;

    @PostConstruct
    void init() {
        if (!StringUtils.hasText(secret)) {
            log.info("未配置 xiaozhi.device-auth.secret，设备接入鉴权未启用");
        }
        visionSecret = StringUtils.hasText(secret) ? secret : UUID.randomUUID().toString();
        if (StringUtils.hasText(allowedDevicesConfig)) {
            allowedDevices = Arrays.stream(allowedDevicesConfig.split(","))
                    .map(String::trim)
                    .filter(StringUtils::hasText)
                    .map(DeviceAuthService::normalize)
                    .collect(Collectors.toSet());
        }
        if (StringUtils.hasText(keyHashesConfig)) {
            for (String entry : keyHashesConfig.split(",")) {
                String[] pair = entry.trim().split("=", 2);
                String mac = DeviceBO.normalizeMac(pair[0]);
                if (pair.length != 2 || !requiresDeviceToken(mac)
                        || !pair[1].matches("[a-fA-F0-9]{64}")
                        || keyHashes.putIfAbsent(mac, HexFormat.of().parseHex(pair[1])) != null) {
                    throw new IllegalArgumentException("请检查设备密钥摘要、MAC、令牌鉴权配置和免检名单");
                }
            }
        }
    }

    /** 配置了 secret 即开启握手鉴权 */
    public boolean isEnabled() {
        return StringUtils.hasText(secret);
    }

    /** 白名单设备免 token 接入 */
    public boolean isAllowedDevice(String deviceId) {
        return deviceId != null && allowedDevices.contains(normalize(deviceId));
    }

    public boolean requiresDeviceToken(String deviceId) {
        return isEnabled() && DeviceBO.isMacAddress(deviceId) && !isAllowedDevice(deviceId);
    }

    /** 只表示已配置，在线身份以握手时的校验结果为准。 */
    public boolean hasDeviceKey(String deviceId) {
        return keyHashes.containsKey(DeviceBO.normalizeMac(deviceId));
    }

    public boolean verifyDeviceKey(String deviceId, String key) {
        byte[] expected = keyHashes.get(DeviceBO.normalizeMac(deviceId));
        if (expected == null || key == null || !key.matches("[a-f0-9]{64}")) {
            return false;
        }
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(key.getBytes(StandardCharsets.US_ASCII));
            return MessageDigest.isEqual(expected, digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    /** 未配置 secret 时返回空串（保持 OTA 原有行为） */
    public String generateDeviceToken(String deviceId) {
        if (!StringUtils.hasText(secret) || !StringUtils.hasText(deviceId)) {
            return "";
        }
        long ts = DateUtils.millis() / 1000;
        return HmacSha256.sign(secret, normalize(deviceId) + "|" + ts, Encoding.URL_SAFE) + "." + ts;
    }

    public boolean verifyDeviceToken(String token, String deviceId) {
        if (!StringUtils.hasText(secret) || !StringUtils.hasText(token) || !StringUtils.hasText(deviceId)) {
            return false;
        }
        int dot = token.lastIndexOf('.');
        if (dot <= 0 || dot == token.length() - 1) {
            return false;
        }
        long ts;
        try {
            ts = Long.parseLong(token.substring(dot + 1));
        } catch (NumberFormatException e) {
            return false;
        }
        long now = DateUtils.millis() / 1000;
        // 300s 容忍设备与服务端时钟偏差
        if (now - ts > expireSeconds || ts - now > 300) {
            return false;
        }
        return HmacSha256.verify(secret, normalize(deviceId) + "|" + ts, token.substring(0, dot), Encoding.URL_SAFE);
    }

    public String generateVisionToken(String sessionId, String deviceId) {
        long exp = DateUtils.millis() / 1000 + expireSeconds;
        // 字段逐个转义再拼接，会话号或设备号里含分隔符时载荷不会被切错段
        String payload = encodeField(sessionId) + "|"
                + encodeField(deviceId == null ? "" : normalize(deviceId)) + "|" + exp;
        return Base64.getUrlEncoder().withoutPadding().encodeToString(payload.getBytes(StandardCharsets.UTF_8))
                + "." + HmacSha256.sign(visionSecret, payload, Encoding.URL_SAFE);
    }

    private static String encodeField(String value) {
        return URLEncoder.encode(value == null ? "" : value, StandardCharsets.UTF_8);
    }

    private static String decodeField(String value) {
        return URLDecoder.decode(value, StandardCharsets.UTF_8);
    }

    /** 校验通过返回载荷，否则返回 null */
    public VisionToken verifyVisionToken(String token) {
        if (!StringUtils.hasText(token)) {
            return null;
        }
        int dot = token.lastIndexOf('.');
        if (dot <= 0 || dot == token.length() - 1) {
            return null;
        }
        String payload;
        try {
            payload = new String(Base64.getUrlDecoder().decode(token.substring(0, dot)), StandardCharsets.UTF_8);
        } catch (IllegalArgumentException e) {
            return null;
        }
        if (!HmacSha256.verify(visionSecret, payload, token.substring(dot + 1), Encoding.URL_SAFE)) {
            return null;
        }
        String[] parts = payload.split("\\|", -1);
        if (parts.length != 3) {
            return null;
        }
        try {
            if (Long.parseLong(parts[2]) < DateUtils.millis() / 1000) {
                return null;
            }
        } catch (NumberFormatException e) {
            return null;
        }
        try {
            return new VisionToken(decodeField(parts[0]), decodeField(parts[1]));
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    public record VisionToken(String sessionId, String deviceId) {
    }

    private static String normalize(String deviceId) {
        return DeviceBO.isMacAddress(deviceId) ? DeviceBO.normalizeMac(deviceId) : deviceId.trim().toLowerCase(Locale.ROOT);
    }
}
