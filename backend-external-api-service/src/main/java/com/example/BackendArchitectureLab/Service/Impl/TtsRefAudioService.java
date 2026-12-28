package com.example.BackendArchitectureLab.Service.Impl;

import com.example.BackendArchitectureLab.Service.ITtsRefAudioService;
import com.example.BackendArchitectureLab.Exception.AppException;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.minio.MinioClient;
import io.minio.PutObjectArgs;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.io.IOException;
import java.util.Map;
import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.UnsupportedAudioFileException;

@Service
@RequiredArgsConstructor
public class TtsRefAudioService implements ITtsRefAudioService {

    private final MinioClient minioClient;
    private final ObjectMapper objectMapper;

    @Value("${minio.bucket}")
    private String bucket;

    @Value("${tts.reference-audio.max-bytes:10485760}")
    private int maxBytes;

    @Override
    public String upload(String channel, MultipartFile file, String text, String lang) throws Exception {
        if (channel == null || !channel.matches("^[a-zA-Z0-9_-]{1,64}$")) {
            throw new AppException("INVALID_VOICE_PROFILE", "參考聲紋識別碼格式不正確", 400);
        }
        if (text == null || text.isBlank() || lang == null || lang.isBlank()) {
            throw new AppException("VALIDATION_ERROR", "參考文字稿與語言不得空白", 400);
        }
        if (maxBytes <= 0 || maxBytes == Integer.MAX_VALUE) {
            throw new IllegalStateException("參考音訊大小上限設定不正確");
        }
        if (file == null || file.isEmpty()) {
            throw new AppException("INVALID_AUDIO", "請上傳有效的 WAV 音訊", 400);
        }
        if (file.getSize() > maxBytes) {
            throw new AppException("FILE_TOO_LARGE", "參考音訊超過大小限制", 413);
        }
        byte[] audioBytes;
        try (InputStream input = file.getInputStream()) {
            audioBytes = input.readNBytes(maxBytes + 1);
        }
        if (audioBytes.length > maxBytes) {
            throw new AppException("FILE_TOO_LARGE", "參考音訊超過大小限制", 413);
        }
        validateWave(audioBytes);
        String baseKey = "tts-refs/" + channel;
        String wavKey = baseKey + "/current.wav";

        try (InputStream audio = new ByteArrayInputStream(audioBytes)) {
            minioClient.putObject(PutObjectArgs.builder()
                    .bucket(bucket)
                    .object(wavKey)
                    .stream(audio, audioBytes.length, -1)
                    .contentType("audio/wav")
                    .build());
        }

        byte[] configBytes = objectMapper.writeValueAsBytes(Map.of("text", text, "lang", lang));
        try (InputStream config = new ByteArrayInputStream(configBytes)) {
            minioClient.putObject(PutObjectArgs.builder()
                    .bucket(bucket)
                    .object(baseKey + "/current.json")
                    .stream(config, configBytes.length, -1)
                    .contentType("application/json")
                    .build());
        }

        return "http://localhost:9000/" + bucket + "/" + wavKey;
    }

    private void validateWave(byte[] audioBytes) {
        // 儲存鍵固定為 current.wav，不能僅信任用戶端提供的 MIME 或副檔名。
        if (audioBytes.length < 12
                || audioBytes[0] != 'R' || audioBytes[1] != 'I'
                || audioBytes[2] != 'F' || audioBytes[3] != 'F'
                || audioBytes[8] != 'W' || audioBytes[9] != 'A'
                || audioBytes[10] != 'V' || audioBytes[11] != 'E') {
            throw new AppException("INVALID_AUDIO", "參考音訊必須為有效的 WAV 格式", 400);
        }
        try (AudioInputStream audio = AudioSystem.getAudioInputStream(new ByteArrayInputStream(audioBytes))) {
            long frameLength = audio.getFrameLength();
            int frameSize = audio.getFormat().getFrameSize();
            if (frameLength <= 0 || frameSize <= 0 || frameLength > audioBytes.length / frameSize
                    || audio.readAllBytes().length != frameLength * frameSize) {
                throw new AppException("INVALID_AUDIO", "參考音訊為空或內容不完整", 400);
            }
        } catch (UnsupportedAudioFileException | IOException exception) {
            throw new AppException("INVALID_AUDIO", "參考音訊必須為有效的 WAV 格式", 400);
        }
    }
}
