package com.xiaozhi.ai.stt;

import com.k2fsa.sherpa.onnx.OnlineStream;
import com.k2fsa.sherpa.onnx.SpeakerEmbeddingExtractor;
import com.k2fsa.sherpa.onnx.SpeakerEmbeddingExtractorConfig;
import com.xiaozhi.device.service.SpeakerProfileStore;
import com.xiaozhi.device.service.SpeakerProfileStore.Profile;
import com.xiaozhi.utils.AudioUtils;
import jakarta.annotation.PreDestroy;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;

/** 本地声纹只用于标记可能的说话人，不参与身份验证或数据授权。 */
@Service
@ConditionalOnProperty("xiaozhi.speaker.model")
public class SpeakerRecognition {
    public static final int MAX_BYTES = AudioUtils.SAMPLE_RATE * 2 * 15;
    private final SpeakerProfileStore profiles;
    private final String modelHash;
    private final SpeakerEmbeddingExtractor extractor;
    private final double threshold;

    public SpeakerRecognition(SpeakerProfileStore profiles, @Value("${xiaozhi.speaker.model}") String model,
            @Value("${xiaozhi.speaker.threshold:0.75}") double threshold) throws IOException, NoSuchAlgorithmException {
        if (!(threshold > 0 && threshold <= 1)) {
            throw new IllegalArgumentException("声纹相似度阈值须大于 0 且不超过 1");
        }
        this.profiles = profiles;
        this.threshold = threshold;
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        try (var in = new DigestInputStream(Files.newInputStream(Path.of(model)), digest)) {
            in.transferTo(OutputStream.nullOutputStream());
        }
        modelHash = HexFormat.of().formatHex(digest.digest());
        extractor = new SpeakerEmbeddingExtractor(SpeakerEmbeddingExtractorConfig.builder()
            .setModel(model).setProvider("cpu").setNumThreads(1).build());
    }

    public boolean enroll(int userId, String deviceId, String name, byte[] pcm) {
        float[] vector = extract(pcm);
        if (vector == null) {
            return false;
        }
        ByteBuffer data = ByteBuffer.allocate(vector.length * Float.BYTES);
        data.asFloatBuffer().put(vector);
        return profiles.save(userId, deviceId, name, modelHash, data.array());
    }

    public Optional<String> identify(int userId, String deviceId, byte[] pcm) {
        List<Profile> known = profiles.profiles(userId, deviceId, modelHash);
        if (known.isEmpty()) {
            return Optional.empty();
        }
        float[] vector = extract(pcm);
        return vector == null ? Optional.empty() : closest(vector, known, threshold);
    }

    private synchronized float[] extract(byte[] pcm) {
        if (pcm.length < AudioUtils.SAMPLE_RATE * 2 * 2 || pcm.length > MAX_BYTES || pcm.length % 2 != 0) {
            return null;
        }
        float[] samples = AudioUtils.pcm16ToFloats(pcm);
        double energy = 0;
        for (float sample : samples) {
            energy += sample * sample;
        }
        if (energy < samples.length * 0.00001) {
            return null;
        }
        OnlineStream stream = extractor.createStream();
        try {
            stream.acceptWaveform(samples, AudioUtils.SAMPLE_RATE);
            stream.inputFinished();
            if (!extractor.isReady(stream)) {
                return null;
            }
            float[] vector = extractor.compute(stream);
            double sum = 0;
            for (float value : vector) {
                sum += value * value;
            }
            if (!Double.isFinite(sum) || sum == 0) {
                return null;
            }
            float length = (float) Math.sqrt(sum);
            for (int i = 0; i < vector.length; i++) {
                vector[i] /= length;
            }
            return vector;
        } finally {
            stream.release();
        }
    }

    /** 登记和识别均使用单位向量。两个候选过于接近时也拒识。 */
    static Optional<String> closest(float[] vector, List<Profile> known, double threshold) {
        double best = -1;
        double second = -1;
        String name = null;
        for (Profile profile : known) {
            if (profile.embedding().length != vector.length * Float.BYTES) {
                continue;
            }
            var enrolled = ByteBuffer.wrap(profile.embedding()).asFloatBuffer();
            double similarity = 0;
            for (float value : vector) {
                similarity += value * enrolled.get();
            }
            if (similarity > best) {
                second = best;
                best = similarity;
                name = profile.name();
            } else if (similarity > second) {
                second = similarity;
            }
        }
        return best >= threshold && best - second >= 0.05 ? Optional.of(name) : Optional.empty();
    }

    @PreDestroy
    public synchronized void close() {
        extractor.release();
    }
}
