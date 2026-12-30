package com.xiaozhi.ai.tts.providers;

import com.xiaozhi.ai.tts.TtsFailedException;
import okio.Buffer;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class VolcengineStreamTest {
    @Test
    void forwardsEachChunkBeforeTerminalFailure() {
        Buffer input = new Buffer().writeUtf8("""
                {"code":0,"data":"AQI="}
                {"code":0,"data":"AwQ="}
                {"code":123}
                """);
        var received = new ArrayList<byte[]>();
        assertThatThrownBy(() -> VolcengineTtsService.readChunkedPcm(input, received::add))
                .isInstanceOf(TtsFailedException.class);
        assertThat(received).containsExactly(new byte[]{1, 2}, new byte[]{3, 4});
    }
}
