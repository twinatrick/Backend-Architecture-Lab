package com.example.BackendArchitectureLab.Service.Impl;

import com.example.BackendArchitectureLab.Exception.AppException;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.minio.MinioClient;
import io.minio.PutObjectArgs;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.util.ReflectionTestUtils;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.Arrays;
import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioFileFormat;
import javax.sound.sampled.AudioSystem;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

class TtsRefAudioServiceTest {
    private MinioClient minio;
    private TtsRefAudioService service;

    @BeforeEach
    void setUp() {
        minio = mock(MinioClient.class);
        service = new TtsRefAudioService(minio, new ObjectMapper());
        ReflectionTestUtils.setField(service, "bucket", "audio");
        ReflectionTestUtils.setField(service, "maxBytes", 1024);
    }

    @Test
    void rejectsTraversalBeforeWriting() {
        AppException exception = assertThrows(AppException.class,
                () -> service.upload("../other", file(new byte[]{1}), "文字", "zh"));
        assertEquals(400, exception.getHttpStatus());
        verifyNoInteractions(minio);
    }

    @Test
    void rejectsSpoofedWaveMimeType() {
        assertThrows(AppException.class,
                () -> service.upload("gf-default", file("not audio".getBytes()), "文字", "zh"));
        verifyNoInteractions(minio);
    }

    @Test
    void rejectsOversizedAudioBeforeWriting() {
        AppException exception = assertThrows(AppException.class,
                () -> service.upload("gf-default", file(new byte[1025]), "文字", "zh"));
        assertEquals(413, exception.getHttpStatus());
        verifyNoInteractions(minio);
    }

    @Test
    void validWaveWritesAudioAndMetadata() throws Exception {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        AudioFormat format = new AudioFormat(16000, 16, 1, true, false);
        try (AudioInputStream input = new AudioInputStream(new ByteArrayInputStream(new byte[320]), format, 160)) {
            AudioSystem.write(input, AudioFileFormat.Type.WAVE, output);
        }
        service.upload("gf-default", file(output.toByteArray()), "文字\"\n", "zh");
        verify(minio, times(2)).putObject(any(PutObjectArgs.class));
    }

    @Test
    void rejectsTruncatedWaveWithoutWriting() throws Exception {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        AudioFormat format = new AudioFormat(16000, 16, 1, true, false);
        try (AudioInputStream input = new AudioInputStream(new ByteArrayInputStream(new byte[320]), format, 160)) {
            AudioSystem.write(input, AudioFileFormat.Type.WAVE, output);
        }
        byte[] truncated = output.toByteArray();
        MockMultipartFile partial = file(Arrays.copyOf(truncated, truncated.length - 20));
        AppException exception = assertThrows(AppException.class,
                () -> service.upload("gf-default", partial, "文字", "zh"));
        assertEquals(400, exception.getHttpStatus());
        verifyNoInteractions(minio);
    }

    private MockMultipartFile file(byte[] content) {
        return new MockMultipartFile("file", "reference.wav", "audio/wav", content);
    }
}
