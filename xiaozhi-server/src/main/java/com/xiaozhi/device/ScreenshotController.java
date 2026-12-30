package com.xiaozhi.device;

import cn.dev33.satoken.annotation.SaCheckPermission;
import cn.dev33.satoken.annotation.SaIgnore;
import com.xiaozhi.common.annotation.AuditLog;
import com.xiaozhi.common.annotation.CheckOwner;
import com.xiaozhi.common.web.ApiResponse;
import com.xiaozhi.common.web.CurrentUser;
import com.xiaozhi.communication.common.ScreenshotExchange;
import com.xiaozhi.storage.ImageUploadPolicy;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.UUID;

@RestController
@RequestMapping("/api/device")
@RequiredArgsConstructor
public class ScreenshotController {
    private final ScreenshotExchange exchange;
    private final ImageUploadPolicy images;

    @PostMapping("/{deviceId}/screenshots")
    @SaCheckPermission("system:device:api:update")
    @CheckOwner(resource = "device", id = "#deviceId", adminBypass = false)
    @AuditLog(module = "设备管理", operation = "请求设备截图")
    public ApiResponse<UUID> capture(@PathVariable String deviceId) {
        return ApiResponse.success(exchange.request(CurrentUser.id(), deviceId));
    }

    @GetMapping("/{deviceId}/screenshots/{request}")
    @SaCheckPermission("system:device:api:list")
    @CheckOwner(resource = "device", id = "#deviceId", adminBypass = false)
    public ResponseEntity<byte[]> read(@PathVariable String deviceId, @PathVariable UUID request) {
        byte[] jpeg = exchange.read(CurrentUser.id(), deviceId, request);
        if (jpeg == null) {
            return ResponseEntity.notFound().cacheControl(CacheControl.noStore()).build();
        }
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).contentType(MediaType.IMAGE_JPEG).body(jpeg);
    }

    @SaIgnore
    @PostMapping(value = "/screenshot-upload", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<Void> upload(@RequestParam UUID ticket, @RequestParam MultipartFile file) throws IOException {
        if (file.isEmpty() || file.getSize() > 1024 * 1024) {
            return ResponseEntity.badRequest().build();
        }
        byte[] data = file.getBytes();
        try {
            if (!MediaType.IMAGE_JPEG_VALUE.equals(images.mimeTypeOf(data))) {
                return ResponseEntity.badRequest().build();
            }
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().build();
        }
        return exchange.upload(ticket, data) ? ResponseEntity.ok().build() : ResponseEntity.status(403).build();
    }
}
