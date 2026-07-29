package com.snnsportmed.edgeapp.controller;

import com.snnsportmed.edgeapp.dto.response.LoginMfaRequiredResponse;
import com.snnsportmed.edgeapp.dto.response.MfaOptionResponse;
import com.snnsportmed.edgeapp.exception.GlobalExceptionHandler;
import com.snnsportmed.edgeapp.exception.UserCredentialsMissingException;
import com.snnsportmed.edgeapp.service.UserAuthenticationSessionState;
import com.snnsportmed.edgeapp.service.UserAuthenticationAuditService;
import com.snnsportmed.edgeapp.service.UserAuthenticationService;
import com.snnsportmed.edgeapp.service.UserAuthenticationSessionService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.autoconfigure.security.oauth2.resource.servlet.OAuth2ResourceServerAutoConfiguration;
import org.springframework.boot.autoconfigure.security.servlet.SecurityAutoConfiguration;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = UserAuthenticationController.class)
@AutoConfigureMockMvc(addFilters = false)
@ActiveProfiles("test")
@Import(GlobalExceptionHandler.class)
@ImportAutoConfiguration(exclude = {
        OAuth2ResourceServerAutoConfiguration.class,
        SecurityAutoConfiguration.class
})
class UserAuthenticationControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private JwtDecoder jwtDecoder;

    @MockBean
    private UserAuthenticationService userAuthenticationService;

    @MockBean
    private UserAuthenticationAuditService userAuthenticationAuditService;

    @MockBean
    private UserAuthenticationSessionService userAuthenticationSessionService;

    @Test
    void loginReturnsMfaRequired() throws Exception {
        when(userAuthenticationService.login(any(), anyString())).thenReturn(ResponseEntity.ok(
                LoginMfaRequiredResponse.builder()
                        .status("mfa_required")
                        .sessionId("edge-sess-abc123")
                        .mfaOptions(List.of(
                                MfaOptionResponse.builder()
                                        .type("email")
                                        .label("Email")
                                        .hint("d***h@hospital.org")
                                        .build()))
                        .build()));

        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"dr.smith@hospital.org\",\"password\":\"secret\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("mfa_required"))
                .andExpect(jsonPath("$.session_id").value("edge-sess-abc123"))
                .andExpect(jsonPath("$.mfa_options[0].type").value("email"));
        verifyNoInteractions(userAuthenticationAuditService);
    }

    @Test
    void loginMissingUsernameReturns400() throws Exception {
    mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"password\":\"secret\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value("400"))
                .andExpect(jsonPath("$.error_code").value("INVALID_REQUEST"))
                .andExpect(jsonPath("$.message").value("Missing required fields: username, password"));
        verify(userAuthenticationAuditService).record(eq(""),
                anyString(),
                eq(UserCredentialsMissingException.AUDIT_OUTCOME));
        verifyNoInteractions(userAuthenticationService);
    }

    @Test
    void loginMissingPasswordReturns400() throws Exception {
        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"u@x.com\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value("400"))
                .andExpect(jsonPath("$.error_code").value("INVALID_REQUEST"))
                .andExpect(jsonPath("$.message").value("Missing required fields: username, password"));
        verify(userAuthenticationAuditService).record(eq("u@x.com"),
                anyString(),
                eq(UserCredentialsMissingException.AUDIT_OUTCOME));
        verifyNoInteractions(userAuthenticationService);
    }

    @Test
    void loginEmptyBodyReturns400() throws Exception {
        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value("400"))
                .andExpect(jsonPath("$.error_code").value("INVALID_REQUEST"))
                .andExpect(jsonPath("$.message").value("Missing required fields: username, password"));
        verify(userAuthenticationAuditService).record(eq(""),
                anyString(),
                eq(UserCredentialsMissingException.AUDIT_OUTCOME));
        verifyNoInteractions(userAuthenticationService);
    }

    @Test
    void mfaChallengeMissingSessionIdReturns400() throws Exception {
        mockMvc.perform(post("/api/auth/mfa/challenge")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"mfa_method\":\"sms\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value("400"))
                .andExpect(jsonPath("$.error_code").value("INVALID_REQUEST"))
                .andExpect(jsonPath("$.message").value("Missing required fields: session_id, mfa_method"));
        verify(userAuthenticationAuditService).record(eq(""),
                anyString(),
                eq(UserCredentialsMissingException.AUDIT_OUTCOME));
        verifyNoInteractions(userAuthenticationService);
    }

    @Test
    void mfaChallengeMissingMfaMethodReturns400AndAuditUsernameWhenSessionPresent() throws Exception {
        when(userAuthenticationSessionService.get(eq("edge-sess-abc")))
                .thenReturn(Optional.of(new UserAuthenticationSessionState(
                        "sh", "cv", "user@hospital.org",
                        Instant.now(),
                        List.of(),
                        0,
                        false,
                        null)));

        mockMvc.perform(post("/api/auth/mfa/challenge")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"session_id\":\"edge-sess-abc\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error_code").value("INVALID_REQUEST"))
                .andExpect(jsonPath("$.message").value("Missing required fields: session_id, mfa_method"));
        verify(userAuthenticationAuditService).record(eq("user@hospital.org"),
                anyString(),
                eq(UserCredentialsMissingException.AUDIT_OUTCOME));
        verifyNoInteractions(userAuthenticationService);
    }

    @Test
    void mfaChallengeEmptyBodyReturns400() throws Exception {
        mockMvc.perform(post("/api/auth/mfa/challenge")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error_code").value("INVALID_REQUEST"))
                .andExpect(jsonPath("$.message").value("Missing required fields: session_id, mfa_method"));
        verify(userAuthenticationAuditService).record(eq(""),
                anyString(),
                eq(UserCredentialsMissingException.AUDIT_OUTCOME));
        verifyNoInteractions(userAuthenticationService);
    }
}
