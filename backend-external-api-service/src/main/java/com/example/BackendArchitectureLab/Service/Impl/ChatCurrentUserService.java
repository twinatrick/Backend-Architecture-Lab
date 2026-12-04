package com.example.BackendArchitectureLab.Service.Impl;

import com.example.BackendArchitectureLab.Dto.Request.ChatRequest;
import com.example.BackendArchitectureLab.Service.IChatCurrentUserService;
import com.example.BackendArchitectureLab.Service.IChatService;
import com.example.BackendArchitectureLab.Util.SecurityUtil;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Flux;

@Service
@RequiredArgsConstructor
public class ChatCurrentUserService implements IChatCurrentUserService {

    private final SecurityUtil securityUtil;
    private final IChatService chatService;

    @Override
    public Flux<String> streamChatForCurrentUser(ChatRequest request) {
        securityUtil.requireCurrentUserId();
        if (request == null || request.getMessages() == null) {
            return Flux.empty();
        }
        return chatService.streamChat(request.getMessages(), request.getTemperature());
    }
}
