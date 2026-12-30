package com.xiaozhi.ai.stt;

import com.xiaozhi.device.service.SpeakerProfileStore.Profile;
import org.junit.jupiter.api.Test;

import java.nio.ByteBuffer;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class SpeakerRecognitionTest {
    private static final float[] QUERY = {1, 0};

    @Test
    void bestMatchAboveThresholdIsReturned() {
        var result = SpeakerRecognition.closest(QUERY, List.of(profile("乙", 0, 1), profile("甲", 1, 0)), 0.75);
        assertThat(result).contains("甲");
    }

    @Test
    void unknownOrAmbiguousVoiceIsNotAssignedToClosestPerson() {
        assertThat(SpeakerRecognition.closest(QUERY, List.of(), 0.75)).isEmpty();
        assertThat(SpeakerRecognition.closest(QUERY, List.of(profile("甲", 0.6f, 0.8f)), 0.75)).isEmpty();
        assertThat(SpeakerRecognition.closest(QUERY, List.of(profile("甲", 1, 0), profile("乙", 1, 0)), 0.75)).isEmpty();
        assertThat(SpeakerRecognition.closest(QUERY, List.of(new Profile("甲", new byte[4])), 0.75)).isEmpty();
    }

    private static Profile profile(String name, float first, float second) {
        return new Profile(name, ByteBuffer.allocate(8).putFloat(first).putFloat(second).array());
    }
}
