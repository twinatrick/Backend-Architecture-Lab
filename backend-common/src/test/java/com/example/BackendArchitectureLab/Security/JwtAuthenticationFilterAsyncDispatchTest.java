package com.example.BackendArchitectureLab.Security;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.DispatcherType;
import jakarta.servlet.FilterChain;
import org.jose4j.jwt.JwtClaims;
import org.jose4j.jwt.consumer.InvalidJwtException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class JwtAuthenticationFilterAsyncDispatchTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void asyncDispatchVerifiesValidBearerTokenAndPopulatesSecurityContext() throws Exception {
        JwtAuthenticationToken tokenVerifier = mock(JwtAuthenticationToken.class);
        JwtClaims claims = new JwtClaims();
        claims.setClaim("email", "async-owner@example.invalid");
        claims.setClaim("userId", "00000000-0000-0000-0000-000000000011");
        when(tokenVerifier.verifyJWT("valid-jwt")).thenReturn(claims);

        JwtAuthenticationFilter filter = new JwtAuthenticationFilter(tokenVerifier, objectMapper, null);
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/catalog-checks/stream");
        request.setDispatcherType(DispatcherType.ASYNC);
        request.addHeader("Authorization", "Bearer valid-jwt");
        MockHttpServletResponse response = new MockHttpServletResponse();

        AtomicReference<Authentication> observedAuth = new AtomicReference<>();
        FilterChain chain = (req, res) -> observedAuth.set(SecurityContextHolder.getContext().getAuthentication());

        filter.doFilter(request, response, chain);

        assertThat(observedAuth.get()).isNotNull();
        assertThat(observedAuth.get().getName()).isEqualTo("async-owner@example.invalid");
        assertThat(response.getStatus()).isEqualTo(200);
    }

    @Test
    void asyncDispatchWithoutTokenLeavesContextUnauthenticatedWithoutBypass() throws Exception {
        JwtAuthenticationToken tokenVerifier = mock(JwtAuthenticationToken.class);
        JwtAuthenticationFilter filter = new JwtAuthenticationFilter(tokenVerifier, objectMapper, null);
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/catalog-checks/stream");
        request.setDispatcherType(DispatcherType.ASYNC);
        MockHttpServletResponse response = new MockHttpServletResponse();

        AtomicReference<Authentication> observedAuth = new AtomicReference<>();
        FilterChain chain = (req, res) -> observedAuth.set(SecurityContextHolder.getContext().getAuthentication());

        filter.doFilter(request, response, chain);

        assertThat(observedAuth.get()).isNull();
        verify(tokenVerifier, never()).verifyJWT(anyString());
    }

    @Test
    void asyncDispatchWithInvalidTokenRejectsWhenUncommittedAndSafelyStopsWhenCommitted() throws Exception {
        JwtAuthenticationToken tokenVerifier = mock(JwtAuthenticationToken.class);
        when(tokenVerifier.verifyJWT("tampered-jwt"))
                .thenThrow(new InvalidJwtException("invalid", List.of(), null));

        JwtAuthenticationFilter filter = new JwtAuthenticationFilter(tokenVerifier, objectMapper, null);

        MockHttpServletRequest uncommittedReq = new MockHttpServletRequest("GET", "/catalog-checks/stream");
        uncommittedReq.setDispatcherType(DispatcherType.ASYNC);
        uncommittedReq.addHeader("Authorization", "Bearer tampered-jwt");
        MockHttpServletResponse uncommittedRes = new MockHttpServletResponse();
        FilterChain uncommittedChain = mock(FilterChain.class);

        filter.doFilter(uncommittedReq, uncommittedRes, uncommittedChain);

        assertThat(uncommittedRes.getStatus()).isEqualTo(401);
        assertThat(uncommittedRes.getContentAsString()).contains("AUTH_ERROR");
        verify(uncommittedChain, never()).doFilter(uncommittedReq, uncommittedRes);

        MockHttpServletRequest committedReq = new MockHttpServletRequest("GET", "/catalog-checks/stream");
        committedReq.setDispatcherType(DispatcherType.ASYNC);
        committedReq.addHeader("Authorization", "Bearer tampered-jwt");
        MockHttpServletResponse committedRes = new MockHttpServletResponse();
        committedRes.getWriter().write("event:complete\n\n");
        committedRes.flushBuffer();
        FilterChain committedChain = mock(FilterChain.class);

        filter.doFilter(committedReq, committedRes, committedChain);

        assertThat(committedRes.isCommitted()).isTrue();
        assertThat(committedRes.getContentAsString()).isEqualTo("event:complete\n\n");
        verify(committedChain, never()).doFilter(committedReq, committedRes);
    }
}
