package com.sciencebot.pos.voicesales.internal.controllers;

import com.sciencebot.pos.config.tenant.TenantContext;
import com.sciencebot.pos.voicesales.VoiceAssistantAccessFacade;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.MediaType;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

/**
 * The server switch is not enough: the platform administrator activates each store. Checked before the audio is read.
 * Requests without a store are left to the endpoint's own authorization.
 */
@Configuration
class VoiceStoreGate implements WebMvcConfigurer, HandlerInterceptor {

    private final VoiceAssistantAccessFacade access;

    VoiceStoreGate(VoiceAssistantAccessFacade access) {
        this.access = access;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(this)
                .addPathPatterns("/api/v1/voice-sales/**")
                .excludePathPatterns("/api/v1/voice-sales/availability");
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) throws IOException {
        Long storeId = TenantContext.getStoreId();
        // Only real endpoints: with the server switch off the path must stay a plain 404.
        if (!(handler instanceof HandlerMethod) || storeId == null || access.isEnabledFor(storeId)) {
            return true;
        }
        response.setStatus(HttpServletResponse.SC_FORBIDDEN);
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.getWriter().write("{\"message\":\"El asistente de caja no está activado para este local.\"}");
        return false;
    }
}
