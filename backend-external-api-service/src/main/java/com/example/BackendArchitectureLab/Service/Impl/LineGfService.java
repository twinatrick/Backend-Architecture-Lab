package com.example.BackendArchitectureLab.Service.Impl;

import com.example.BackendArchitectureLab.DataAccess.ILineGfMessageDataAccess;
import com.example.BackendArchitectureLab.DataAccess.ILineGfSessionDataAccess;
import com.example.BackendArchitectureLab.Dto.Request.ChatRequest;
import com.example.BackendArchitectureLab.Dto.Request.TtsRequest;
import com.example.BackendArchitectureLab.Entity.LineGfMessage;
import com.example.BackendArchitectureLab.Entity.LineGfSession;
import com.example.BackendArchitectureLab.Feign.AiPyServiceFeignClient;
import com.example.BackendArchitectureLab.Mapper.GfSessionMapper;
import com.example.BackendArchitectureLab.Service.ILineGfService;
import com.example.BackendArchitectureLab.Service.ISttService;
import com.example.BackendArchitectureLab.Service.ITtsService;
import com.example.BackendArchitectureLab.Service.IUsageTrackService;
import com.example.BackendArchitectureLab.Util.TransactionExecutor;
import com.example.BackendArchitectureLab.Vo.ChatResponseVo;
import com.example.BackendArchitectureLab.Vo.LineGfSessionVo;
import com.example.BackendArchitectureLab.Vo.TtsResponseVo;
import com.linecorp.bot.client.LineBlobClient;
import com.linecorp.bot.client.LineMessagingClient;
import com.linecorp.bot.client.MessageContentResponse;
import com.linecorp.bot.model.ReplyMessage;
import com.linecorp.bot.model.message.AudioMessage;
import com.linecorp.bot.model.message.TextMessage;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.net.URI;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class LineGfService implements ILineGfService {
    static final String AI_FAILURE_REPLY = "⚠️ AI 對話服務暫時無法回應，請稍後再試";

    @Qualifier("gfLineMessagingClient")
    private final LineMessagingClient messagingClient;
    @Qualifier("gfLineBlobClient")
    private final LineBlobClient blobClient;
    private final AiPyServiceFeignClient aiPyServiceFeignClient;
    private final ITtsService ttsService;
    private final ISttService sttService;
    private final IUsageTrackService usageTrackService;
    private final ILineGfSessionDataAccess sessionDataAccess;
    private final ILineGfMessageDataAccess messageDataAccess;
    private final GfSessionMapper gfSessionMapper;
    private final TransactionExecutor transactionExecutor;

    @Value("${OUT_URL:}")
    private String outUrl;

    @Value("${line.gf.voice-enabled:false}")
    private boolean voiceEnabledGlobal;

    @Override
    public void handleText(String replyToken, String text, String userId) {
        doHandleText(replyToken, text, userId);
    }

    private void doHandleText(String replyToken, String text, String userId) {
        if (userId == null || userId.isBlank()) {
            log.warn("LINE 女友服務收到無效的 userId: replyToken={}", replyToken);
            return;
        }
        if (text.startsWith("#")) {
            handleCommand(replyToken, text, userId);
            return;
        }

        Optional<LineGfSession> sessionOpt = transactionExecutor.executeReadOnly(
                () -> sessionDataAccess.findByUserId(userId));
        if (sessionOpt.isEmpty()) {
            return;
        }
        LineGfSession session = sessionOpt.get();

        if (Boolean.TRUE.equals(session.getPendingPrompt())) {
            transactionExecutor.runWritable(() -> {
                LineGfSession target = sessionDataAccess.findByUserId(userId).orElse(session);
                target.setPrompt(text);
                target.setPendingPrompt(false);
                LineGfSession saved = sessionDataAccess.save(target);
                if (saved.getId() != null) {
                    messageDataAccess.deleteBySessionId(saved.getId());
                }
            });
            replyText(replyToken, "✅ 已設定提示詞");
            return;
        }

        if (Boolean.TRUE.equals(session.getActive())) {
            handleAiChat(replyToken, text, userId, session);
        }
    }

    private void handleCommand(String replyToken, String text, String userId) {
        if ("#啟用女友".equals(text)) {
            toggleGf(replyToken, userId, true);
        } else if ("#關閉女友".equals(text)) {
            toggleGf(replyToken, userId, false);
        } else if ("#啟用語音".equals(text)) {
            setVoiceEnabled(replyToken, userId, true);
        } else if ("#關閉語音".equals(text)) {
            setVoiceEnabled(replyToken, userId, false);
        } else if ("#狀態".equals(text)) {
            showStatus(replyToken, userId);
        } else if ("#幫助".equals(text)) {
            showHelp(replyToken);
        } else if (text.startsWith("#提示詞 ")) {
            setPrompt(replyToken, userId, text.substring(4).trim());
        } else if ("#提示詞".equals(text)) {
            transactionExecutor.runWritable(() -> {
                LineGfSession session = sessionDataAccess.findByUserId(userId).orElse(new LineGfSession());
                session.setUserId(userId);
                session.setPendingPrompt(true);
                sessionDataAccess.save(session);
            });
            replyText(replyToken, "請輸入提示詞內容，直接傳送即可：");
        } else if (text.startsWith("#女友名稱 ")) {
            setGfName(replyToken, userId, text.substring(5).trim());
        } else if (text.startsWith("#女友頭像 ")) {
            setGfAvatar(replyToken, userId, text.substring(5).trim());
        } else if (text.startsWith("#語言 ")) {
            setLanguage(replyToken, userId, text.substring(4).trim().toLowerCase());
        } else if ("#設定說話語音".equals(text)) {
            replyText(replyToken, "LINE 不支援上傳語音樣本，請使用 Discord 進行語音設定");
        } else {
            replyText(replyToken, "未知指令，請輸入 #幫助 查看可用指令");
        }
    }

    private void setLanguage(String replyToken, String userId, String lang) {
        if (!List.of("zh", "ja", "en").contains(lang)) {
            replyText(replyToken, "❌ 不支援的語言。目前僅支援: zh (繁中), ja (日文), en (英文)");
            return;
        }
        transactionExecutor.runWritable(() -> {
            LineGfSession session = sessionDataAccess.findByUserId(userId).orElse(new LineGfSession());
            session.setUserId(userId);
            session.setLanguage(lang);
            sessionDataAccess.save(session);
        });
        replyText(replyToken, "✅ 已將女友語言設定為：" + lang);
    }

    private void toggleGf(String replyToken, String userId, boolean enable) {
        transactionExecutor.runWritable(() -> {
            LineGfSession session = sessionDataAccess.findByUserId(userId).orElse(new LineGfSession());
            session.setUserId(userId);
            session.setActive(enable);
            if (enable && session.getPrompt() == null) {
                session.setPrompt("你是一個可愛的女朋友，用溫柔關心的語氣回覆");
            }
            sessionDataAccess.save(session);
        });
        replyText(replyToken, enable ? "✅ 已啟用女友對話模式" : "❌ 已關閉女友對話模式");
    }

    private void setVoiceEnabled(String replyToken, String userId, boolean enable) {
        transactionExecutor.runWritable(() -> {
            LineGfSession session = sessionDataAccess.findByUserId(userId).orElse(new LineGfSession());
            session.setUserId(userId);
            session.setVoiceEnabled(enable);
            sessionDataAccess.save(session);
        });
        replyText(replyToken, enable ? "✅ 已啟用語音回覆（文字回覆）" : "❌ 已關閉語音回覆");
    }

    private void setPrompt(String replyToken, String userId, String prompt) {
        transactionExecutor.runWritable(() -> {
            LineGfSession session = sessionDataAccess.findByUserId(userId).orElse(new LineGfSession());
            session.setUserId(userId);
            session.setPrompt(prompt);
            LineGfSession saved = sessionDataAccess.save(session);
            if (saved.getId() != null) {
                messageDataAccess.deleteBySessionId(saved.getId());
            }
        });
        replyText(replyToken, "✅ 已設定提示詞");
    }

    private void setGfName(String replyToken, String userId, String gfName) {
        transactionExecutor.runWritable(() -> {
            LineGfSession session = sessionDataAccess.findByUserId(userId).orElse(new LineGfSession());
            session.setUserId(userId);
            session.setGfName(gfName);
            sessionDataAccess.save(session);
        });
        replyText(replyToken, "✅ 已設定女友名稱：" + gfName);
    }

    private void setGfAvatar(String replyToken, String userId, String gfAvatarUrl) {
        transactionExecutor.runWritable(() -> {
            LineGfSession session = sessionDataAccess.findByUserId(userId).orElse(new LineGfSession());
            session.setUserId(userId);
            session.setGfAvatarUrl(gfAvatarUrl);
            sessionDataAccess.save(session);
        });
        replyText(replyToken, "✅ 已設定女友頭像（LINE 僅記錄，無法實際更改顯示圖片）");
    }

    private void showStatus(String replyToken, String userId) {
        String statusReply = transactionExecutor.executeReadOnly(() -> {
            Optional<LineGfSession> opt = sessionDataAccess.findByUserId(userId);
            if (opt.isEmpty()) {
                return null;
            }
            LineGfSession s = opt.get();
            StringBuilder sb = new StringBuilder();
            sb.append("女友模式：").append(Boolean.TRUE.equals(s.getActive()) ? "✅ 啟用" : "❌ 關閉").append("\n");
            sb.append("語音回覆：").append(Boolean.TRUE.equals(s.getVoiceEnabled()) ? "✅ 啟用" : "❌ 關閉").append("\n");
            sb.append("女友語言：").append(s.getLanguage() != null ? s.getLanguage() : "zh").append("\n");
            sb.append("女友名稱：").append(s.getGfName() != null ? s.getGfName() : "預設").append("\n");
            sb.append("提示詞：").append(s.getPrompt() != null
                    ? s.getPrompt().substring(0, Math.min(30, s.getPrompt().length())) + "..."
                    : "未設定").append("\n");
            if (s.getId() != null) {
                long count = messageDataAccess.countBySessionId(s.getId());
                sb.append("對話歷史：").append(count).append(" 則");
            } else {
                sb.append("對話歷史：無");
            }
            return sb.toString();
        });
        if (statusReply == null) {
            replyText(replyToken, "❌ 尚未設定女友對話模式\n請輸入 #啟用女友 開始使用");
            return;
        }
        replyText(replyToken, statusReply);
    }

    private void showHelp(String replyToken) {
        replyText(replyToken, """
                可用指令：
                #啟用女友 - 啟用對話模式
                #關閉女友 - 關閉對話模式
                #提示詞 [內容] - 設定角色提示詞
                #女友名稱 [名稱] - 設定女友名稱
                #女友頭像 [網址] - 設定女友頭像網址
                #啟用語音 - 啟用語音回覆
                #關閉語音 - 關閉語音回覆
                #語言 [zh/ja/en] - 設定女友語言
                #狀態 - 查看目前設定
                #幫助 - 顯示此訊息
                """);
    }

    private void handleAiChat(String replyToken, String text, String userId, LineGfSession initialSession) {
        // 階段一：短交易保存使用者輸入並組裝最近 20 則對話上下文
        PreparedChatTurn prepared = transactionExecutor.executeWritable(() -> {
            LineGfSession currentSession = initialSession;
            if (currentSession.getId() == null) {
                currentSession = sessionDataAccess.save(currentSession);
            }
            LineGfMessage userMsg = LineGfMessage.builder()
                    .sessionId(currentSession.getId())
                    .role("user")
                    .content(text)
                    .build();
            messageDataAccess.save(userMsg);

            List<LineGfMessage> recentMessages = messageDataAccess.findRecentMessages(currentSession.getId(), 20);
            LineGfSessionVo sessionVo = gfSessionMapper.toVo(currentSession);
            List<Map<String, String>> messages = sessionVo.buildSystemMessage();
            for (LineGfMessage msg : recentMessages) {
                Map<String, String> messageMap = new HashMap<>();
                messageMap.put("role", msg.getRole());
                messageMap.put("content", msg.getContent());
                if (msg.getSenderName() != null) {
                    messageMap.put("name", msg.getSenderName());
                }
                messages.add(messageMap);
            }
            boolean voiceEnable = voiceEnabledGlobal && Boolean.TRUE.equals(currentSession.getVoiceEnabled());
            return new PreparedChatTurn(currentSession.getId(), currentSession.getGfName(), voiceEnable, sessionVo, messages);
        });

        usageTrackService.track("line-gf", "chat", "char", (long) text.length());

        // 階段二：交易外執行 AI 對話推論，失敗時明確回覆且不寫入假 assistant 紀錄
        String reply;
        try {
            ChatRequest chatRequest = new ChatRequest(prepared.messages(), null, false);
            ChatResponseVo chatResponse = aiPyServiceFeignClient.chat(chatRequest);
            reply = chatResponse != null ? chatResponse.getContent() : null;
            if (reply == null || reply.isBlank()) {
                throw new IllegalStateException("AI 對話回應內容為空");
            }
        } catch (Exception ex) {
            log.warn("LINE 女友 AI 對話推論失敗: userId={}, sessionId={}", userId, prepared.sessionId(), ex);
            replyText(replyToken, AI_FAILURE_REPLY);
            return;
        }

        // 階段三：短交易保存 assistant 回覆結果
        final String assistantReply = reply;
        transactionExecutor.runWritable(() -> {
            LineGfMessage assistantMsg = LineGfMessage.builder()
                    .sessionId(prepared.sessionId())
                    .role("assistant")
                    .content(assistantReply)
                    .senderName(prepared.gfName())
                    .build();
            messageDataAccess.save(assistantMsg);
        });

        // 階段四：交易外執行 TTS 合成與 LINE 回覆
        if (prepared.voiceEnable()) {
            try {
                LineGfSessionVo sessionVo = prepared.sessionVo();
                String lang = sessionVo.getLanguage() != null ? sessionVo.getLanguage() : "zh";
                String speechText = TtsService.filterActionsForTts(assistantReply);
                if (speechText.isEmpty()) {
                    speechText = assistantReply;
                }

                TtsRequest ttsRequest = TtsRequest.builder()
                        .text(speechText)
                        .language(lang)
                        .voiceSampleKey(sessionVo.getVoiceSampleKey())
                        .voiceSampleText(sessionVo.getVoiceSampleText())
                        .voiceSampleLang(lang)
                        .build();
                TtsResponseVo ttsResponse = aiPyServiceFeignClient.synthesize(ttsRequest);
                String audioUrl = ttsResponse.getAudioUrl();
                String presignedUrl;
                if (outUrl != null && !outUrl.isBlank()) {
                    String fileName = audioUrl.substring(audioUrl.lastIndexOf("/") + 1);
                    presignedUrl = outUrl.trim() + "/external/public/audio/stream/" + fileName;
                } else {
                    presignedUrl = ttsService.getPresignedUrl(audioUrl);
                }

                Long duration = Long.valueOf(Math.max(2000, speechText.length() * 300));
                messagingClient.replyMessage(new ReplyMessage(replyToken, List.of(
                        new TextMessage(assistantReply),
                        new AudioMessage(URI.create(presignedUrl), duration)
                ))).join();
            } catch (Exception e) {
                log.error("LINE 女友語音合成失敗", e);
                messagingClient.replyMessage(new ReplyMessage(replyToken, new TextMessage(assistantReply + "\n（語音合成失敗）"))).join();
            }
        } else {
            replyText(replyToken, assistantReply);
        }
    }

    @Override
    public void handleAudio(String replyToken, String messageId, String userId) {
        if (userId == null || userId.isBlank()) {
            log.warn("LINE 女友服務收到無效的 userId: replyToken={}, messageId={}", replyToken, messageId);
            return;
        }
        try {
            MessageContentResponse content = blobClient.getMessageContent(messageId).get();
            byte[] audioBytes;
            try (content) {
                audioBytes = content.getStream().readAllBytes();
            }

            LineGfSession session = transactionExecutor.executeReadOnly(
                    () -> sessionDataAccess.findByUserId(userId)).orElse(new LineGfSession());
            String lang = session.getLanguage() != null ? session.getLanguage() : "zh";

            String text = sttService.recognizeAndTrack(audioBytes, lang, "line-gf");
            if (text.isEmpty()) {
                replyText(replyToken, "（聽不清楚你說什麼...）");
                return;
            }

            doHandleText(replyToken, text, userId);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            log.error("LINE 女友聽取語音中斷", e);
            replyText(replyToken, "聽取語音中斷");
        } catch (Exception e) {
            log.error("LINE 女友聽取語音失敗", e);
            replyText(replyToken, "聽取語音失敗，請稍後再試");
        }
    }

    private void replyText(String replyToken, String text) {
        messagingClient.replyMessage(new ReplyMessage(replyToken, new TextMessage(text))).join();
    }

    private record PreparedChatTurn(
            UUID sessionId,
            String gfName,
            boolean voiceEnable,
            LineGfSessionVo sessionVo,
            List<Map<String, String>> messages) {
    }
}
