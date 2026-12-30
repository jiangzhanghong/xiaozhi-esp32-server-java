package com.xiaozhi.device;

import cn.dev33.satoken.annotation.SaCheckPermission;
import com.xiaozhi.common.annotation.AuditLog;
import com.xiaozhi.common.annotation.CheckOwner;
import com.xiaozhi.common.annotation.Sensitive;
import com.xiaozhi.common.web.ApiResponse;
import com.xiaozhi.common.web.CurrentUser;
import com.xiaozhi.device.model.DeviceNotification;
import com.xiaozhi.device.service.DeviceNotificationService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;
import java.util.List;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/device/{deviceId}/notifications")
public class DeviceNotificationController {
    private final DeviceNotificationService notifications;

    public record NotificationReq(@Sensitive @NotBlank @Size(max = 300) String text, LocalDateTime dueAt) {
    }

    @PostMapping
    @SaCheckPermission("system:device:api:update")
    @CheckOwner(resource = "device", id = "#deviceId")
    @AuditLog(module = "设备管理", operation = "创建语音播报")
    public ApiResponse<Void> create(@PathVariable String deviceId, @Valid @RequestBody NotificationReq req) {
        return notifications.enqueue(deviceId, CurrentUser.id(), req.text(), req.dueAt())
            ? ApiResponse.success("已排队") : ApiResponse.badRequest("请使用本人已绑定角色且配置独立密钥的设备，预约时间必须在未来");
    }

    @GetMapping
    @SaCheckPermission("system:device:api:list")
    @CheckOwner(resource = "device", id = "#deviceId")
    public ApiResponse<List<DeviceNotification>> pending(@PathVariable String deviceId) {
        return ApiResponse.success(notifications.pending(deviceId, CurrentUser.id()));
    }

    @DeleteMapping("/{id}")
    @SaCheckPermission("system:device:api:update")
    @CheckOwner(resource = "device", id = "#deviceId")
    @AuditLog(module = "设备管理", operation = "取消语音播报")
    public ApiResponse<Void> cancel(@PathVariable String deviceId, @PathVariable long id) {
        return notifications.remove(id, deviceId, CurrentUser.id())
            ? ApiResponse.success() : ApiResponse.notFound("未找到待播报消息");
    }
}
