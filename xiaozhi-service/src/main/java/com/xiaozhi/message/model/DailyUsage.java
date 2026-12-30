package com.xiaozhi.message.model;

import java.time.LocalDate;

public record DailyUsage(LocalDate date, long messages, long activeDevices, Long tokens, Long firstTokenMs) {
}
