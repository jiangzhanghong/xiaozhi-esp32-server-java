package com.xiaozhi.device;

import com.xiaozhi.communication.ServerAddressProvider;
import com.xiaozhi.communication.common.ScreenshotExchange;
import com.xiaozhi.storage.ImageUploadPolicy;
import com.xiaozhi.utils.JsonUtil;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.mock.web.MockMultipartFile;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.time.Duration;
import java.util.HashMap;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class ScreenshotControllerTest {
    @Test
    @SuppressWarnings("unchecked")
    void jpegTicketCanOnlyBeUsedOnceAndResultBelongsToRequesterAndDevice() throws Exception {
        var store = new HashMap<String, String>();
        var redis = mock(StringRedisTemplate.class);
        ValueOperations<String, String> values = mock(ValueOperations.class);
        when(redis.opsForValue()).thenReturn(values);
        when(values.setIfAbsent(anyString(), anyString(), any(Duration.class))).thenReturn(true);
        doAnswer(call -> store.put(call.getArgument(0), call.getArgument(1)))
            .when(values).set(anyString(), anyString(), eq(Duration.ofSeconds(60)));
        when(values.getAndDelete(anyString())).thenAnswer(call -> store.remove(call.getArgument(0)));
        when(values.get(anyString())).thenAnswer(call -> store.get(call.getArgument(0)));
        var addresses = mock(ServerAddressProvider.class);
        when(addresses.getServerAddress()).thenReturn("https://example.org");
        var exchange = new ScreenshotExchange(redis, addresses);
        var controller = new ScreenshotController(exchange, new ImageUploadPolicy());
        var request = exchange.request(1, "one");
        var payload = ArgumentCaptor.forClass(String.class);
        verify(redis).convertAndSend(eq(ScreenshotExchange.CHANNEL), payload.capture());
        var capture = JsonUtil.fromJson(payload.getValue(), ScreenshotExchange.Capture.class);
        UUID ticket = UUID.fromString(capture.url().split("ticket=")[1]);
        assertThat(ticket).isNotEqualTo(request);
        MockMultipartFile invalid = new MockMultipartFile("file", "abc".getBytes());
        assertThat(controller.upload(ticket, invalid).getStatusCode().value()).isEqualTo(400);
        var bytes = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(2, 2, BufferedImage.TYPE_INT_RGB), "jpeg", bytes);
        MockMultipartFile file = new MockMultipartFile("file", bytes.toByteArray());
        assertThat(controller.upload(ticket, file).getStatusCode().value()).isEqualTo(200);
        assertThat(controller.upload(ticket, file).getStatusCode().value()).isEqualTo(403);
        assertThat(exchange.read(1, "one", request)).isEqualTo(bytes.toByteArray());
        assertThat(exchange.read(2, "one", request)).isNull();
        assertThat(exchange.read(1, "two", request)).isNull();
    }
}
