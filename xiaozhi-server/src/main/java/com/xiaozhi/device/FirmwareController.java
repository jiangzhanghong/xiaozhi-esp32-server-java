package com.xiaozhi.device;

import cn.dev33.satoken.annotation.SaCheckPermission;
import com.xiaozhi.common.annotation.AuditLog;
import com.xiaozhi.common.annotation.CheckOwner;
import com.xiaozhi.common.model.req.FirmwareReq;
import com.xiaozhi.common.web.ApiResponse;
import com.xiaozhi.common.web.CurrentUser;
import com.xiaozhi.device.service.FirmwareService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/device")
@RequiredArgsConstructor
public class FirmwareController {
    private final FirmwareService firmware;

    @PostMapping("/firmware")
    @SaCheckPermission("system:device:api:batch-update")
    @CheckOwner(resource = "device", id = "#req.deviceIds")
    @AuditLog(module = "设备管理", operation = "安排分批固件升级")
    public ApiResponse<Void> schedule(@Valid @RequestBody FirmwareReq req) {
        firmware.schedule(CurrentUser.id(), req);
        return ApiResponse.success();
    }

    @GetMapping("/{deviceId}/firmware")
    @SaCheckPermission("system:device:api:list")
    @CheckOwner(resource = "device", id = "#deviceId")
    public ApiResponse<List<FirmwareService.Release>> history(@PathVariable String deviceId) {
        return ApiResponse.success(firmware.history(CurrentUser.id(), deviceId));
    }
}
