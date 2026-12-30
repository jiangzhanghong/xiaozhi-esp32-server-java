package com.xiaozhi.ai.tts.providers;

import com.xiaozhi.common.model.bo.ConfigBO;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class VolcengineVoiceResourceTest {
    @Test
    void onlyPrepaidClonedVoicesUseIclResource() {
        var stock = new VolcengineTtsService(new ConfigBO(), "zh_female_xiaohe_uranus_bigtts", 1d, 1d, ".");
        var clone = new VolcengineTtsService(new ConfigBO(), "S_Test01", 1d, 1d, ".");
        assertThat(stock.resolveResourceId()).isEqualTo("seed-tts-2.0");
        assertThat(clone.resolveResourceId()).isEqualTo("seed-icl-2.0");
    }
}
