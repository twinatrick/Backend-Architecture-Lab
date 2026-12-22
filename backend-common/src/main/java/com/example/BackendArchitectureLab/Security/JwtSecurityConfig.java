package com.example.BackendArchitectureLab.Security;

import com.example.BackendArchitectureLab.Vo.ResponseType;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.config.annotation.authentication.configuration.AuthenticationConfiguration;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.factory.PasswordEncoderFactories;
import org.springframework.security.crypto.password.DelegatingPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

@Configuration
@EnableWebSecurity
@EnableMethodSecurity
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
public class JwtSecurityConfig {

    @Bean
    @ConditionalOnMissingBean(SecurityFilterChain.class)
    public SecurityFilterChain securityFilterChain(
            HttpSecurity http,
            JwtAuthenticationFilter jwtAuthenticationFilter,
            IgnoreUrlsProvider ignoreUrlsProvider,
            ObjectMapper objectMapper) throws Exception {
        String[] ignoredUrls = ignoreUrlsProvider.getIgnoredUrls();

        http
            .csrf(AbstractHttpConfigurer::disable)
            .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .exceptionHandling(errors -> errors
                    .authenticationEntryPoint((request, response, exception) ->
                            writeSecurityError(response, objectMapper, 401, "AUTH_ERROR", "Unauthorized"))
                    .accessDeniedHandler((request, response, exception) ->
                            writeSecurityError(response, objectMapper, 403, "FORBIDDEN", "Forbidden")))
            .authorizeHttpRequests(auth -> {
                if (ignoredUrls.length > 0) {
                    auth.requestMatchers(ignoredUrls).permitAll();
                }
                auth.anyRequest().authenticated();
            })
            .addFilterBefore(jwtAuthenticationFilter, UsernamePasswordAuthenticationFilter.class);

        return http.build();
    }

    private void writeSecurityError(HttpServletResponse response, ObjectMapper objectMapper,
                                    int status, String errorType, String message) throws IOException {
        response.setStatus(status);
        response.setContentType("application/json;charset=UTF-8");
        objectMapper.writeValue(response.getWriter(), ResponseType.Fail(errorType, message, status));
    }

    @Bean
    public AuthenticationManager authenticationManager(AuthenticationConfiguration authenticationConfiguration) throws Exception {
        return authenticationConfiguration.getAuthenticationManager();
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
        PasswordEncoder delegatingPasswordEncoder = PasswordEncoderFactories.createDelegatingPasswordEncoder();
        ((DelegatingPasswordEncoder) delegatingPasswordEncoder).setDefaultPasswordEncoderForMatches(new BCryptPasswordEncoder());
        return delegatingPasswordEncoder;
    }

    @Bean
    public JwtAuthenticationToken jwtAuthenticationToken(
            @Value("${jwt.secret.use}") String jwtSecret,
            @Value("${jwt.issuer:BackendArchitectureLab}") String jwtIssuer,
            @Value("${jwt.audience:BackendArchitectureLab}") String jwtAudience,
            @Value("${jwt.expiration-minutes:60}") long expirationMinutes) {
        return new JwtAuthenticationToken(jwtSecret, jwtIssuer, jwtAudience, expirationMinutes);
    }

    @Bean
    public JwtAuthenticationFilter jwtAuthenticationFilter(
            JwtAuthenticationToken jwtAuthenticationToken,
            ObjectMapper objectMapper,
            ObjectProvider<UserDetailsService> userDetailsServiceProvider) {
        return new JwtAuthenticationFilter(
                jwtAuthenticationToken,
                objectMapper,
                userDetailsServiceProvider.getIfAvailable());
    }
}
