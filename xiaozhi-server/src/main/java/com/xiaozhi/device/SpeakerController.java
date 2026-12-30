package com.xiaozhi.device;

import cn.dev33.satoken.annotation.SaCheckPermission;
import com.xiaozhi.ai.stt.SpeakerRecognition;
import com.xiaozhi.common.annotation.AuditLog;
import com.xiaozhi.common.annotation.CheckOwner;
import com.xiaozhi.common.model.bo.DeviceBO;
import com.xiaozhi.common.web.ApiResponse;
import com.xiaozhi.common.web.CurrentUser;
import com.xiaozhi.device.service.SpeakerProfileStore;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/device/{deviceId}/speakers")
public class SpeakerController {
    private final Optional<SpeakerRecognition> recognition;
    private final SpeakerProfileStore profiles;

    @PostMapping(consumes = "application/octet-stream")
    @SaCheckPermission("system:device:api:update")
    @CheckOwner(resource = "device", id = "#deviceId")
    @AuditLog(module = "设备管理", operation = "登记声纹")
    public ApiResponse<Void> enroll(@PathVariable String deviceId, @RequestParam String name,
                                    @RequestParam boolean consent, HttpServletRequest request) throws IOException {
        if (!consent || !DeviceBO.isMacAddress(deviceId) || !name.matches("[\\p{L}0-9_-]{1,32}")) {
            return ApiResponse.badRequest("请确认已获说话人许可并指定实体设备和合法别名");
        }
        if (recognition.isEmpty()) {
            return ApiResponse.badRequest("未配置声纹模型");
        }
        byte[] pcm = request.getInputStream().readNBytes(SpeakerRecognition.MAX_BYTES + 1);
        return recognition.get().enroll(CurrentUser.id(), deviceId, name, pcm)
            ? ApiResponse.success() : ApiResponse.badRequest("请检查设备归属并提供 2 至 15 秒清晰单人语音");
    }

    @PostMapping(value = "/identify", consumes = "application/octet-stream")
    @SaCheckPermission("system:device:api:update")
    @CheckOwner(resource = "device", id = "#deviceId")
    @AuditLog(module = "设备管理", operation = "识别说话人")
    public ApiResponse<Map<String, String>> identify(@PathVariable String deviceId, @RequestParam boolean consent,
                                                     HttpServletRequest request) throws IOException {
        if (!consent || !DeviceBO.isMacAddress(deviceId)) {
            return ApiResponse.badRequest("请确认已获说话人许可并指定实体设备");
        }
        if (recognition.isEmpty()) {
            return ApiResponse.badRequest("未配置声纹模型");
        }
        byte[] pcm = request.getInputStream().readNBytes(SpeakerRecognition.MAX_BYTES + 1);
        return ApiResponse.success(Map.of("speaker", recognition.get().identify(CurrentUser.id(), deviceId, pcm).orElse("")));
    }

    @GetMapping
    @SaCheckPermission("system:device:api:list")
    @CheckOwner(resource = "device", id = "#deviceId")
    public ApiResponse<List<String>> names(@PathVariable String deviceId) {
        return ApiResponse.success(profiles.names(CurrentUser.id(), deviceId));
    }

    @DeleteMapping
    @SaCheckPermission("system:device:api:update")
    @CheckOwner(resource = "device", id = "#deviceId")
    @AuditLog(module = "设备管理", operation = "删除声纹")
    public ApiResponse<Void> remove(@PathVariable String deviceId, @RequestParam String name) {
        return profiles.delete(CurrentUser.id(), deviceId, name)
            ? ApiResponse.success() : ApiResponse.notFound("未找到登记记录");
    }
}
