package com.xiaozhi.dialogue.llm.tool.function;

import com.xiaozhi.ai.llm.tool.ToolCallStringResultConverter;
import com.xiaozhi.ai.tool.ToolsGlobalRegistry;
import com.xiaozhi.ai.tool.session.ToolSession;
import com.xiaozhi.common.model.bo.DeviceBO;
import com.xiaozhi.communication.common.ChatSession;
import com.xiaozhi.communication.common.SessionManager;
import com.xiaozhi.device.service.DeviceNotificationService;
import com.xiaozhi.dialogue.llm.tool.ToolContextSessions;
import lombok.RequiredArgsConstructor;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.function.FunctionToolCallback;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.time.format.DateTimeParseException;
import java.util.Map;

@Component
@RequiredArgsConstructor
public class ReminderFunction implements ToolsGlobalRegistry.GlobalFunction {
    private final SessionManager sessions;
    private final DeviceNotificationService notifications;

    @Override
    public ToolCallback getFunctionCallTool(ToolSession session) {
        return FunctionToolCallback.builder(getToolName(), (Map<String, String> params, ToolContext context) -> {
            ChatSession current = ToolContextSessions.sessionOf(sessions, context);
            DeviceBO device = current != null ? current.getDevice() : null;
            if (device == null || !current.isDeviceVerified() || device.getUserId() == null || !DeviceBO.isMacAddress(device.getDeviceId())) {
                return "请在已绑定并验证独立密钥的实体设备上设置提醒";
            }
            String time = params.get("time");
            if (time == null) {
                return "请说明提醒时间";
            }
            try {
                LocalDateTime dueAt = LocalDateTime.parse(time);
                return notifications.enqueue(device.getDeviceId(), device.getUserId(), params.get("text"), dueAt)
                    ? "已在本设备设置一次提醒，时间为" + time
                    : "设置失败，请检查设备绑定、未来的提醒时间和播报内容";
            } catch (DateTimeParseException e) {
                return "无法识别提醒时间";
            } catch (IllegalArgumentException e) {
                return "提醒需要设备独立密钥，请联系管理员检查配置";
            }
        }).description("用户明确要求设定一次性语音提醒或闹钟时调用。时间不明确时先询问，不能设置重复闹钟。")
            .inputSchema("""
                {"type":"object","properties":{
                  "time":{"type":"string","description":"本地日期时间，格式 yyyy-MM-ddTHH:mm:ss"},
                  "text":{"type":"string","description":"到时直接朗读的提醒内容，闹钟可用‘闹钟响了’","maxLength":300}
                },"required":["time","text"]}
                """)
            .inputType(Map.class)
            .toolCallResultConverter(ToolCallStringResultConverter.INSTANCE)
            .build();
    }

    @Override
    public String getToolName() {
        return "schedule_reminder";
    }

    @Override
    public String getToolDescription() {
        return "语音提醒与闹钟";
    }
}
