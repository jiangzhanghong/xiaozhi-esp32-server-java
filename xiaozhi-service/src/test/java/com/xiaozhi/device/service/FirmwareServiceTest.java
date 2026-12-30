package com.xiaozhi.device.service;

import com.xiaozhi.common.model.req.FirmwareReq;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class FirmwareServiceTest {
    private final LocalDateTime start = LocalDateTime.of(2035, 5, 2, 12, 30);
    private final FirmwareReq req = new FirmwareReq(List.of("a", "b", "c"), "board", "2.10.0",
        start, start.plusHours(1), 2, 15);

    @Test
    void batchOrderingAndHalfOpenWindow() {
        assertThat(FirmwareService.start(req, 1)).isEqualTo(start);
        LocalDateTime third = FirmwareService.start(req, 2);
        assertThat(third).isEqualTo(start.plusMinutes(15));
        var release = new FirmwareService.Release(1, req.board(), req.version(), third, req.endsAt(), null, null);
        assertThat(FirmwareService.eligible(release, "2.9.9", third.minusSeconds(1))).isFalse();
        assertThat(FirmwareService.eligible(release, "2.9.9", third)).isTrue();
        assertThat(FirmwareService.eligible(release, "2.9.9", req.endsAt())).isFalse();
        for (String version : List.of("2.10.0", "2.11.0", "3.0.0", "", "2.9.0-dev")) {
            assertThat(FirmwareService.eligible(release, version, third)).isFalse();
        }
    }

    @Test
    void refusesUntrustedOriginAndTooShortWindowBeforeWriting() {
        var service = new FirmwareService(new JdbcTemplate(), "http://example.org");
        assertThatThrownBy(() -> service.schedule(5, req)).isInstanceOf(IllegalArgumentException.class)
            .hasMessageContaining("HTTPS");
        var trusted = new FirmwareService(new JdbcTemplate(), "https://fw.example.org");
        var narrow = new FirmwareReq(req.deviceIds(), req.board(), req.version(), start, start.plusMinutes(15), 2, 15);
        assertThatThrownBy(() -> trusted.schedule(5, narrow)).isInstanceOf(IllegalArgumentException.class)
            .hasMessageContaining("窗口");
    }
}
