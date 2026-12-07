package com.example.BackendArchitectureLab.Service;

import com.example.BackendArchitectureLab.Dto.Request.ChatRequest;
import reactor.core.publisher.Flux;

public interface IChatCurrentUserService {

    Flux<String> streamChatForCurrentUser(ChatRequest request);
}
