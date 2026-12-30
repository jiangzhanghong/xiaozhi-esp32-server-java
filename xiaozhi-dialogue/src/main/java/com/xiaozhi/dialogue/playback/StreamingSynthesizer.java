package com.xiaozhi.dialogue.playback;

import com.xiaozhi.ai.tts.StreamingTtsService;
import com.xiaozhi.ai.tts.TtsService;
import com.xiaozhi.common.Speech;
import com.xiaozhi.communication.common.ChatSession;
import reactor.core.publisher.Flux;
import reactor.core.scheduler.Schedulers;

import java.io.ByteArrayOutputStream;
import java.util.Arrays;

public class StreamingSynthesizer extends Synthesizer {
    private final StreamingTtsService streaming;

    public StreamingSynthesizer(ChatSession session, StreamingTtsService tts, Player player, TtsService fallback) {
        super(session, tts, player, fallback);
        this.streaming = tts;
    }

    @Override
    protected Flux<Speech> roleSentence(String text, String mood) {
        return Flux.create(sink -> {
            var task = Schedulers.boundedElastic().schedule(() -> {
                try {
                    // 下游按偶数字节切 PCM16 样本；分块边界落在半个样本上时留到下一块拼齐。
                    ByteArrayOutputStream pending = new ByteArrayOutputStream(1);
                    streaming.streamPcm(text, pcm -> {
                        if (sink.isCancelled() || pcm.length == 0) {
                            return;
                        }
                        byte[] data = pcm;
                        if (pending.size() > 0) {
                            pending.writeBytes(pcm);
                            data = pending.toByteArray();
                            pending.reset();
                        }
                        if ((data.length & 1) != 0) {
                            pending.write(data[data.length - 1]);
                            data = Arrays.copyOf(data, data.length - 1);
                        }
                        if (!sink.isCancelled() && data.length > 0) {
                            sink.next(new Speech(data));
                        }
                    });
                    sink.complete();
                } catch (Exception e) {
                    if (!sink.isCancelled()) {
                        sink.error(e);
                    }
                }
            });
            sink.onCancel(task);
        });
    }
}
