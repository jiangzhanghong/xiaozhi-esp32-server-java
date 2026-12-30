package com.xiaozhi.mcpserver;

import cn.dev33.satoken.annotation.SaCheckPermission;
import cn.dev33.satoken.annotation.SaMode;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.NullNode;
import com.xiaozhi.common.annotation.AuditLog;
import com.xiaozhi.common.annotation.Sensitive;
import com.xiaozhi.common.web.CurrentUser;
import com.xiaozhi.message.service.MessageService;
import com.xiaozhi.utils.JsonUtil;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/** 无状态 MCP Streamable HTTP，只开放登录账号本人的只读统计。 */
@RestController
@RequiredArgsConstructor
public class UsageMcpController {
    private final MessageService messages;

    public record Request(String jsonrpc, JsonNode id, String method, @Sensitive JsonNode params) {}

    @PostMapping(value = "/api/mcp", consumes = MediaType.APPLICATION_JSON_VALUE, produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    @SaCheckPermission(value = {"system:role:memory:chat:api:list", "system:chat"}, mode = SaMode.OR)
    @AuditLog(module = "MCP", operation = "查询对话统计")
    public ResponseEntity<String> handle(@RequestBody Request req,
                                         @RequestHeader(value = "Origin", required = false) String origin) {
        // 仅接受非浏览器客户端，避免跨站借用浏览器会话。
        if (origin != null) {
            return ResponseEntity.status(403).build();
        }
        if (!"2.0".equals(req.jsonrpc()) || req.method() == null
                || (req.id() != null && !req.id().isIntegralNumber() && !req.id().isTextual())) {
            return error(NullNode.instance, -32600, "Invalid request");
        }
        if (req.id() == null) {
            return ResponseEntity.accepted().build();
        }
        return switch (req.method()) {
            case "initialize" -> result(req.id(), Map.of("protocolVersion", "2025-06-18",
                    "capabilities", Map.of("tools", Map.of()),
                    "serverInfo", Map.of("name", "xiaozhi-usage", "version", "1.0")));
            case "ping" -> result(req.id(), Map.of());
            case "tools/list" -> result(req.id(), Map.of("tools", List.of(Map.of(
                    "name", "weekly_usage", "description", "查询当前用户最近七日的对话统计",
                    "inputSchema", Map.of("type", "object", "properties", Map.of(), "additionalProperties", false)))));
            case "tools/call" -> {
                if (req.params() == null || !"weekly_usage".equals(req.params().path("name").asText())
                        || (req.params().has("arguments") && (!req.params().get("arguments").isObject()
                        || !req.params().get("arguments").isEmpty()))) {
                    yield error(req.id(), -32602, "Invalid tool or arguments");
                }
                String text = JsonUtil.toJson(messages.weeklyUsage(CurrentUser.id()));
                yield result(req.id(), Map.of("content", List.of(Map.of("type", "text", "text", text))));
            }
            default -> error(req.id(), -32601, "Method not found");
        };
    }

    private ResponseEntity<String> result(JsonNode id, Object result) {
        return event(Map.of("jsonrpc", "2.0", "id", id, "result", result));
    }

    private ResponseEntity<String> error(JsonNode id, int code, String message) {
        return event(Map.of("jsonrpc", "2.0", "id", id, "error", Map.of("code", code, "message", message)));
    }

    private ResponseEntity<String> event(Object payload) {
        return ResponseEntity.ok().contentType(MediaType.TEXT_EVENT_STREAM)
                .body("event: message\ndata: " + JsonUtil.toJson(payload) + "\n\n");
    }
}
