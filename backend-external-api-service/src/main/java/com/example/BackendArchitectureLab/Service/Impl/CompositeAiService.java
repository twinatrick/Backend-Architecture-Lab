package com.example.BackendArchitectureLab.Service.Impl;

import com.example.BackendArchitectureLab.Service.IAiService;
import com.example.BackendArchitectureLab.Util.AiModelPool;
import com.example.BackendArchitectureLab.Vo.AiJobPostingVo;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jsoup.Jsoup;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.util.List;

@Slf4j
@Primary
@Service
@RequiredArgsConstructor
public class CompositeAiService implements IAiService {

    private static final int MAX_TEXT_LENGTH = 30000;

    private final GeminiService geminiService;
    private final GroqService groqService;
    private final DeepSeekService deepSeekService;
    private final GitHubModelsService gitHubModelsService;

    @Autowired(required = false)
    private AiModelPool configuredModelPool;

    private volatile AiModelPool fallbackModelPool;

    @Override
    public List<AiJobPostingVo> analyzeJobPostings(String companyName, String htmlContent) {
        String cleanText = cleanHtmlToText(htmlContent);
        return resolveModelPool().analyzeJobPostings(companyName, cleanText);
    }

    private AiModelPool resolveModelPool() {
        if (configuredModelPool != null) {
            return configuredModelPool;
        }
        AiModelPool local = fallbackModelPool;
        if (local == null) {
            synchronized (this) {
                local = fallbackModelPool;
                if (local == null) {
                    local = new AiModelPool(
                            List.of(
                                    new AiModelPool.ProviderSpec("gemini", 200_000, geminiService),
                                    new AiModelPool.ProviderSpec("groq", 32_000, groqService),
                                    new AiModelPool.ProviderSpec("deepseek", 120_000, deepSeekService),
                                    new AiModelPool.ProviderSpec("github-models", 30_000, gitHubModelsService)),
                            "gemini,groq,deepseek,github-models",
                            Clock.systemUTC(),
                            AiModelPool.PoolPolicy.defaults());
                    fallbackModelPool = local;
                }
            }
        }
        return local;
    }

    private String cleanHtmlToText(String html) {
        if (html == null || html.isBlank()) {
            return "";
        }
        String text = Jsoup.parse(html).text();
        if (text.length() > MAX_TEXT_LENGTH) {
            text = text.substring(0, MAX_TEXT_LENGTH);
        }
        return text;
    }
}
