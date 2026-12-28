package com.example.BackendArchitectureLab.Service.Impl;

import com.example.BackendArchitectureLab.DataAccess.ILineGfMessageDataAccess;
import com.example.BackendArchitectureLab.DataAccess.ILineGfSessionDataAccess;
import com.example.BackendArchitectureLab.Entity.LineGfMessage;
import com.example.BackendArchitectureLab.Entity.LineGfSession;
import com.example.BackendArchitectureLab.Feign.AiPyServiceFeignClient;
import com.example.BackendArchitectureLab.Mapper.GfSessionMapper;
import com.example.BackendArchitectureLab.Service.ISttService;
import com.example.BackendArchitectureLab.Service.ITtsService;
import com.example.BackendArchitectureLab.Service.IUsageTrackService;
import com.example.BackendArchitectureLab.Util.TransactionExecutor;
import com.example.BackendArchitectureLab.Dto.Request.ChatRequest;
import com.example.BackendArchitectureLab.Dto.Request.TtsRequest;
import com.example.BackendArchitectureLab.Vo.ChatResponseVo;
import com.example.BackendArchitectureLab.Vo.LineGfSessionVo;
import com.example.BackendArchitectureLab.Vo.TtsResponseVo;
import com.linecorp.bot.client.LineBlobClient;
import com.linecorp.bot.client.LineMessagingClient;
import com.linecorp.bot.model.ReplyMessage;
import com.linecorp.bot.model.message.AudioMessage;
import com.linecorp.bot.model.message.TextMessage;
import com.linecorp.bot.model.response.BotApiResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class LineGfServiceTest {

    @Mock
    private LineMessagingClient messagingClient;

    @Mock
    private LineBlobClient blobClient;

    @Mock
    private AiPyServiceFeignClient aiPyServiceFeignClient;

    @Mock
    private ITtsService ttsService;

    @Mock
    private ISttService sttService;

    @Mock
    private IUsageTrackService usageTrackService;

    @Mock
    private ILineGfSessionDataAccess sessionDataAccess;

    @Mock
    private ILineGfMessageDataAccess messageDataAccess;

    @Mock
    private GfSessionMapper gfSessionMapper;

    @Mock
    private TransactionExecutor transactionExecutor;

    private final AtomicBoolean insideShortTransaction = new AtomicBoolean(false);

    private LineGfService service;

    @BeforeEach
    void setUp() {
        lenient().when(transactionExecutor.executeWritable(any())).thenAnswer(invocation -> {
            Supplier<?> supplier = invocation.getArgument(0);
            insideShortTransaction.set(true);
            try {
                return supplier.get();
            } finally {
                insideShortTransaction.set(false);
            }
        });
        lenient().when(transactionExecutor.executeReadOnly(any())).thenAnswer(invocation -> {
            Supplier<?> supplier = invocation.getArgument(0);
            insideShortTransaction.set(true);
            try {
                return supplier.get();
            } finally {
                insideShortTransaction.set(false);
            }
        });
        lenient().doAnswer(invocation -> {
            Runnable runnable = invocation.getArgument(0);
            insideShortTransaction.set(true);
            try {
                runnable.run();
            } finally {
                insideShortTransaction.set(false);
            }
            return null;
        }).when(transactionExecutor).runWritable(any());

        service = new LineGfService(
                messagingClient,
                blobClient,
                aiPyServiceFeignClient,
                ttsService,
                sttService,
                usageTrackService,
                sessionDataAccess,
                messageDataAccess,
                gfSessionMapper,
                transactionExecutor
        );
    }

    @Test
    @DisplayName("handleText 遇 null 或空白 userId 應安全略過，不存取 Session 或下游")
    void handleText_ShouldSafelyIgnore_whenUserIdNullOrBlank() {
        assertDoesNotThrow(() -> service.handleText("token1", "Hello", null));
        assertDoesNotThrow(() -> service.handleText("token2", "Hello", ""));
        assertDoesNotThrow(() -> service.handleText("token3", "Hello", "   "));

        verifyNoInteractions(sessionDataAccess, messageDataAccess, messagingClient, aiPyServiceFeignClient);
    }

    @Test
    @DisplayName("handleAudio 遇 null 或空白 userId 應安全略過，不存取 Blob 或下游")
    void handleAudio_ShouldSafelyIgnore_whenUserIdNullOrBlank() {
        assertDoesNotThrow(() -> service.handleAudio("token1", "msg1", null));
        assertDoesNotThrow(() -> service.handleAudio("token2", "msg2", ""));
        assertDoesNotThrow(() -> service.handleAudio("token3", "msg3", "   "));

        verifyNoInteractions(blobClient, sessionDataAccess, messageDataAccess, messagingClient, sttService);
    }

    @Test
    @DisplayName("handleText 在啟用模式下應分別保存 user 與 assistant 訊息至 1:N 訊息表並回覆")
    void handleText_WhenActive_ShouldPersistMessagesInOneToManyTable() {
        UUID sessionId = UUID.randomUUID();
        LineGfSession session = new LineGfSession();
        session.setUserId("user-123");
        session.setActive(true);
        session.setGfName("小美");
        session.setId(sessionId);

        when(sessionDataAccess.findByUserId("user-123")).thenReturn(Optional.of(session));
        when(gfSessionMapper.toVo(session)).thenReturn(LineGfSessionVo.builder().gfName("小美").build());
        when(messageDataAccess.findRecentMessages(sessionId, 20)).thenReturn(Collections.emptyList());
        when(aiPyServiceFeignClient.chat(any(ChatRequest.class))).thenReturn(ChatResponseVo.builder().content("哈囉呀！").build());
        when(messagingClient.replyMessage(any(ReplyMessage.class)))
                .thenReturn(CompletableFuture.completedFuture(mock(BotApiResponse.class)));

        service.handleText("token-123", "今天過得好嗎？", "user-123");

        ArgumentCaptor<LineGfMessage> messageCaptor = ArgumentCaptor.forClass(LineGfMessage.class);
        verify(messageDataAccess, times(2)).save(messageCaptor.capture());

        List<LineGfMessage> saved = messageCaptor.getAllValues();
        assertEquals("user", saved.get(0).getRole());
        assertEquals("今天過得好嗎？", saved.get(0).getContent());
        assertEquals(sessionId, saved.get(0).getSessionId());

        assertEquals("assistant", saved.get(1).getRole());
        assertEquals("哈囉呀！", saved.get(1).getContent());
        assertEquals("小美", saved.get(1).getSenderName());
        assertEquals(sessionId, saved.get(1).getSessionId());
    }

    @Test
    @DisplayName("handleText 指令 #狀態 應透過 messageDataAccess 統計對話歷史數量")
    void handleCommand_Status_ShouldCountMessagesViaMessageDataAccess() {
        UUID sessionId = UUID.randomUUID();
        LineGfSession session = new LineGfSession();
        session.setUserId("user-456");
        session.setActive(true);
        session.setPrompt("溫柔的女友");
        session.setId(sessionId);

        when(sessionDataAccess.findByUserId("user-456")).thenReturn(Optional.of(session));
        when(messageDataAccess.countBySessionId(sessionId)).thenReturn(15L);
        when(messagingClient.replyMessage(any(ReplyMessage.class)))
                .thenReturn(CompletableFuture.completedFuture(mock(BotApiResponse.class)));

        service.handleText("token-status", "#狀態", "user-456");

        verify(messageDataAccess).countBySessionId(sessionId);
        verify(messagingClient).replyMessage(any(ReplyMessage.class));
    }

    @Test
    @DisplayName("handleText 當處於 pendingPrompt 狀態時應更新提示詞並清空歷史對話訊息")
    void handleText_WhenPendingPrompt_ShouldUpdatePromptAndClearHistory() {
        UUID sessionId = UUID.randomUUID();
        LineGfSession session = new LineGfSession();
        session.setUserId("user-789");
        session.setPendingPrompt(true);
        session.setId(sessionId);

        when(sessionDataAccess.findByUserId("user-789")).thenReturn(Optional.of(session));
        when(sessionDataAccess.save(any(LineGfSession.class))).thenReturn(session);
        when(messagingClient.replyMessage(any(ReplyMessage.class)))
                .thenReturn(CompletableFuture.completedFuture(mock(BotApiResponse.class)));

        service.handleText("token-prompt", "你是一位知性大姐姐", "user-789");

        ArgumentCaptor<LineGfSession> sessionCaptor = ArgumentCaptor.forClass(LineGfSession.class);
        verify(sessionDataAccess).save(sessionCaptor.capture());
        assertEquals("你是一位知性大姐姐", sessionCaptor.getValue().getPrompt());
        assertEquals(false, sessionCaptor.getValue().getPendingPrompt());
        verify(messageDataAccess).deleteBySessionId(sessionId);
        verify(messagingClient).replyMessage(any(ReplyMessage.class));
    }

    @Test
    @DisplayName("handleText 應在短交易外呼叫 AI 側車與 LINE 回覆，且 AI 失敗時不寫入假 assistant 紀錄並回覆明確錯誤")
    void handleText_ShouldExecuteAiAndLineReplyOutsideShortTransactionsAndSurfaceAiFailure() {
        UUID sessionId = UUID.randomUUID();
        LineGfSession session = new LineGfSession();
        session.setUserId("user-tx");
        session.setActive(true);
        session.setGfName("小美");
        session.setId(sessionId);

        when(sessionDataAccess.findByUserId("user-tx")).thenReturn(Optional.of(session));
        when(gfSessionMapper.toVo(session)).thenReturn(LineGfSessionVo.builder().gfName("小美").build());
        when(messageDataAccess.findRecentMessages(sessionId, 20)).thenReturn(Collections.emptyList());

        AtomicBoolean aiCalledOutsideTransaction = new AtomicBoolean(false);
        AtomicBoolean replyCalledOutsideTransaction = new AtomicBoolean(false);
        when(aiPyServiceFeignClient.chat(any(ChatRequest.class))).thenAnswer(inv -> {
            aiCalledOutsideTransaction.set(!insideShortTransaction.get());
            throw new IllegalStateException("sidecar down");
        });
        when(messagingClient.replyMessage(any(ReplyMessage.class))).thenAnswer(inv -> {
            replyCalledOutsideTransaction.set(!insideShortTransaction.get());
            return CompletableFuture.completedFuture(mock(BotApiResponse.class));
        });

        service.handleText("token-tx", "在嗎？", "user-tx");

        assertTrue(aiCalledOutsideTransaction.get());
        assertTrue(replyCalledOutsideTransaction.get());

        // 僅寫入 1 筆 user 訊息，不寫入假 assistant 訊息。
        ArgumentCaptor<LineGfMessage> messageCaptor = ArgumentCaptor.forClass(LineGfMessage.class);
        verify(messageDataAccess, times(1)).save(messageCaptor.capture());
        assertEquals("user", messageCaptor.getValue().getRole());

        ArgumentCaptor<ReplyMessage> replyCaptor = ArgumentCaptor.forClass(ReplyMessage.class);
        verify(messagingClient).replyMessage(replyCaptor.capture());
        TextMessage textReply = (TextMessage) replyCaptor.getValue().getMessages().get(0);
        assertTrue(textReply.getText().contains("AI 對話服務暫時無法回應"));
    }

    @Test
    @DisplayName("handleText 支援全部管理指令且均在短交易外呼叫 LINE replyMessage")
    void handleCommand_AllSupportedCommandsExecuteReplyOutsideShortTransaction() {
        LineGfSession existing = new LineGfSession();
        existing.setId(UUID.randomUUID());
        existing.setUserId("user-cmd");
        when(sessionDataAccess.findByUserId("user-cmd")).thenReturn(Optional.of(existing));
        when(sessionDataAccess.findByUserId("user-empty")).thenReturn(Optional.empty());
        when(sessionDataAccess.save(any(LineGfSession.class))).thenAnswer(inv -> inv.getArgument(0));
        when(messagingClient.replyMessage(any(ReplyMessage.class))).thenAnswer(inv -> {
            assertFalse(insideShortTransaction.get());
            return CompletableFuture.completedFuture(mock(BotApiResponse.class));
        });

        List<String> commands = List.of(
                "#啟用女友",
                "#關閉女友",
                "#啟用語音",
                "#關閉語音",
                "#幫助",
                "#提示詞 溫柔體貼",
                "#提示詞",
                "#女友名稱 小晴",
                "#女友頭像 https://example.com/a.png",
                "#語言 ja",
                "#語言 fr",
                "#設定說話語音",
                "#不存在指令"
        );
        for (String cmd : commands) {
            service.handleText("tok", cmd, "user-cmd");
        }
        service.handleText("tok-empty", "#狀態", "user-empty");

        verify(messagingClient, times(commands.size() + 1)).replyMessage(any(ReplyMessage.class));
    }

    @Test
    @DisplayName("handleText 啟用語音時於交易外合成 TTS 並回傳音訊訊息，TTS 失敗時降級文字提示")
    void handleText_WhenVoiceEnabled_SynthesizesOutsideTransactionAndFallsBackWhenTtsFails() {
        ReflectionTestUtils.setField(service, "voiceEnabledGlobal", true);
        ReflectionTestUtils.setField(service, "outUrl", "https://media.example.com");

        UUID sessionId = UUID.randomUUID();
        LineGfSession session = new LineGfSession();
        session.setId(sessionId);
        session.setUserId("user-voice");
        session.setActive(true);
        session.setVoiceEnabled(true);
        session.setGfName("小美");

        when(sessionDataAccess.findByUserId("user-voice")).thenReturn(Optional.of(session));
        when(gfSessionMapper.toVo(session)).thenReturn(
                LineGfSessionVo.builder().gfName("小美").language("zh").voiceSampleKey("gf-default").build());
        when(messageDataAccess.findRecentMessages(sessionId, 20)).thenReturn(List.of(
                LineGfMessage.builder().role("assistant").content("嗨").senderName("小美").build()));
        ChatResponseVo chatVo = new ChatResponseVo();
        chatVo.setContent("早安（微笑）今天過得好嗎");
        when(aiPyServiceFeignClient.chat(any(ChatRequest.class))).thenReturn(chatVo);

        TtsResponseVo ttsVo = new TtsResponseVo();
        ttsVo.setAudioUrl("tts/reply-1.m4a");
        when(aiPyServiceFeignClient.synthesize(any(TtsRequest.class))).thenAnswer(inv -> {
            assertFalse(insideShortTransaction.get());
            return ttsVo;
        });
        when(messagingClient.replyMessage(any(ReplyMessage.class)))
                .thenReturn(CompletableFuture.completedFuture(mock(BotApiResponse.class)));

        service.handleText("tok-v1", "早安", "user-voice");

        // 第二輪模擬 TTS 失敗降級為文字提示
        when(aiPyServiceFeignClient.synthesize(any(TtsRequest.class)))
                .thenThrow(new IllegalStateException("TTS failed"));
        service.handleText("tok-v2", "再聊一下", "user-voice");

        ArgumentCaptor<ReplyMessage> replyCaptor = ArgumentCaptor.forClass(ReplyMessage.class);
        verify(messagingClient, times(2)).replyMessage(replyCaptor.capture());
        List<ReplyMessage> replies = replyCaptor.getAllValues();
        assertEquals(2, replies.get(0).getMessages().size());
        assertTrue(replies.get(0).getMessages().get(1) instanceof AudioMessage);
        TextMessage fallbackMsg = (TextMessage) replies.get(1).getMessages().get(0);
        assertTrue(fallbackMsg.getText().contains("語音合成失敗"));
    }
}
