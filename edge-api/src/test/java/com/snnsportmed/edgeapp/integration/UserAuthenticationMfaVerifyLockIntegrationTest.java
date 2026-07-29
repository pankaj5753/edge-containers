package com.snnsportmed.edgeapp.integration;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.snnsportmed.edgeapp.okta.IdxLoginResult;
import com.snnsportmed.edgeapp.okta.IdxMfaAnswerResult;
import com.snnsportmed.edgeapp.okta.MfaOptionBinding;
import com.snnsportmed.edgeapp.okta.OktaIdxClient;
import com.snnsportmed.edgeapp.service.ClpAuthExchangeClient;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;
import java.util.Map;

import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = "edge.session.mfa-max-attempts=2")
@AutoConfigureMockMvc(addFilters = false)
@ActiveProfiles("test")
class UserAuthenticationMfaVerifyLockIntegrationTest {

    private static final List<MfaOptionBinding> MFA_BINDINGS = List.of(
            new MfaOptionBinding("sms", "Phone (SMS)", "+1 ***", Map.of("id", "s1", "methodType", "sms")));

    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private OktaIdxClient oktaIdxClient;

    @MockBean
    private ClpAuthExchangeClient clpAuthExchangeClient;

    @Test
    void mfaVerifyThirdWrongCodeReturns423LockedWhenMaxAttemptsIs2() throws Exception {
        when(oktaIdxClient.login(eq("lock@hospital.org"), eq("pw")))
                .thenReturn(new IdxLoginResult.MfaRequired("sh-lock", "cv-lock", MFA_BINDINGS));
        when(oktaIdxClient.answerChallenge(eq("sh-lock"), anyString()))
                .thenReturn(new IdxMfaAnswerResult.WrongPasscode(null));

        String loginBody = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"lock@hospital.org\",\"password\":\"pw\"}"))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        String sessionId = OBJECT_MAPPER.readTree(loginBody).get("session_id").asText();

        mockMvc.perform(post("/api/auth/mfa/verify")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"session_id\":\"" + sessionId + "\",\"mfa_code\":\"111111\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error_code").value("INVALID_MFA_CODE"))
                .andExpect(jsonPath("$.attempts_remaining").value(1));

        mockMvc.perform(post("/api/auth/mfa/verify")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"session_id\":\"" + sessionId + "\",\"mfa_code\":\"222222\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error_code").value("INVALID_MFA_CODE"))
                .andExpect(jsonPath("$.attempts_remaining").value(0));

        mockMvc.perform(post("/api/auth/mfa/verify")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"session_id\":\"" + sessionId + "\",\"mfa_code\":\"333333\"}"))
                .andExpect(status().isLocked())
                .andExpect(jsonPath("$.error_code").value("MFA_LOCKED"))
                .andExpect(jsonPath("$.retry").value(false));
    }
}
