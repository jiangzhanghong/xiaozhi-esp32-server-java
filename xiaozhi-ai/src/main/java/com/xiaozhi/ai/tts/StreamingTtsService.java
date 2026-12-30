package com.xiaozhi.ai.tts;

import java.util.function.Consumer;

public interface StreamingTtsService extends TtsService {
    /** 按顺序交付 16 kHz 单声道 PCM16，直到该句合成结束或线程被打断。 */
    void streamPcm(String text, Consumer<byte[]> output) throws Exception;
}
