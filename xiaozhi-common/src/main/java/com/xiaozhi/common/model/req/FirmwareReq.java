package com.xiaozhi.common.model.req;

import com.fasterxml.jackson.annotation.JsonFormat;
import jakarta.validation.constraints.*;

import java.time.LocalDateTime;
import java.util.List;

public record FirmwareReq(
    @NotEmpty @Size(max = 200) List<@NotBlank String> deviceIds,
    @NotNull @Pattern(regexp = "[a-zA-Z0-9_-]{1,50}") String board,
    @NotNull @Pattern(regexp = "[0-9]{1,6}(\\.[0-9]{1,6}){2}") String version,
    @NotNull @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss") LocalDateTime startsAt,
    @NotNull @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss") LocalDateTime endsAt,
    @Min(1) @Max(200) int batchSize,
    @Min(1) @Max(1440) int intervalMinutes
) {}
