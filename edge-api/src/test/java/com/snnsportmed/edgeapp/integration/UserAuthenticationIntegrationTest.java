package com.snnsportmed.edgeapp.integration;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.snnsportmed.edgeapp.dto.response.MfaVerifySuccessResponse;
import com.snnsportmed.edgeapp.okta.IdxChallengeResult;
import com.snnsportmed.edgeapp.okta.IdxLoginResult;
import com.snnsportmed.edgeapp.okta.IdxMfaAnswerResult;
import com.snnsportmed.edgeapp.okta.MfaOptionBinding;
import com.snnsportmed.edgeapp.okta.OktaTokenBundle;
import com.snnsportmed.edgeapp.service.ClpAuthExchangeClient;
import com.snnsportmed.edgeapp.exception.AuthServiceUnavailableException;
import com.snnsportmed.edgeapp.okta.OktaIdxClient;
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

import static org.hamcrest.Matchers.startsWith;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc(addFilters = false)
@ActiveProfiles("test")
class UserAuthenticationIntegrationTest {

    private static final List<MfaOptionBinding> MFA_BINDINGS = List.of(
            new MfaOptionBinding("email", "Email", "d***h@hospital.org", Map.of("id", "e1", "methodType", "email")),
            new MfaOptionBinding("sms", "Phone (SMS)", "+1 XXX-XXX-1234", Map.of("id", "s1", "methodType", "sms")));

    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private OktaIdxClient oktaIdxClient;

    @MockBean
    private ClpAuthExchangeClient clpAuthExchangeClient;

    @Test
    void loginReturnsMfaRequired() throws Exception {
        when(oktaIdxClient.login(eq("dr.smith@hospital.org"), eq("any")))
                .thenReturn(new IdxLoginResult.MfaRequired("stub-state-handle", "stub-code-verifier", MFA_BINDINGS));

        mockMvc.perform(post("/api/auth/login")
                        .header("X-Forwarded-For", "10.0.0.11")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"dr.smith@hospital.org\",\"password\":\"any\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("mfa_required"))
                .andExpect(jsonPath("$.session_id", startsWith("edge-sess-")))
                .andExpect(jsonPath("$.mfa_options").isArray())
                .andExpect(jsonPath("$.mfa_options[0].type").value("email"))
                .andExpect(jsonPath("$.mfa_options[0].label").value("Email"))
                .andExpect(jsonPath("$.mfa_options[0].hint").value("d***h@hospital.org"))
                .andExpect(jsonPath("$.mfa_options[1].type").value("sms"))
                .andExpect(jsonPath("$.mfa_options[1].label").value("Phone (SMS)"))
                .andExpect(jsonPath("$.mfa_options[1].hint").value("+1 XXX-XXX-1234"));
    }

    @Test
    void mfaChallengeReturnsMfaSent() throws Exception {
        when(oktaIdxClient.login(eq("mfa.user@hospital.org"), eq("pw")))
                .thenReturn(new IdxLoginResult.MfaRequired("stub-state-handle", "stub-code-verifier", MFA_BINDINGS));
        when(oktaIdxClient.challengeAuthenticator(eq("stub-state-handle"), any(MfaOptionBinding.class)))
                .thenReturn(new IdxChallengeResult.Success("new-state-handle", "Verification code sent to +1 XXX XXX X234."));

        String loginBody = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"mfa.user@hospital.org\",\"password\":\"pw\"}"))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        String sessionId = OBJECT_MAPPER.readTree(loginBody).get("session_id").asText();

        mockMvc.perform(post("/api/auth/mfa/challenge")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"session_id\":\"" + sessionId + "\",\"mfa_method\":\"sms\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("mfa_sent"))
                .andExpect(jsonPath("$.session_id").value(sessionId))
                .andExpect(jsonPath("$.mfa_method").value("sms"))
                .andExpect(jsonPath("$.message").value("Verification code sent to +1 XXX XXX X234."));
    }

    @Test
    void mfaChallengeUnknownSessionReturns401() throws Exception {
        mockMvc.perform(post("/api/auth/mfa/challenge")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"session_id\":\"edge-sess-deadbeef000\",\"mfa_method\":\"sms\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error_code").value("SESSION_EXPIRED"))
                .andExpect(jsonPath("$.retry").value(false));
    }

    @Test
    void mfaChallengeDeliveryFailedReturns422() throws Exception {
        when(oktaIdxClient.login(eq("deliver@fail.org"), eq("pw")))
                .thenReturn(new IdxLoginResult.MfaRequired("sh-df", "cv", MFA_BINDINGS));
        when(oktaIdxClient.challengeAuthenticator(eq("sh-df"), any(MfaOptionBinding.class)))
                .thenReturn(new IdxChallengeResult.DeliveryFailed());

        String loginBody = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"deliver@fail.org\",\"password\":\"pw\"}"))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        String sessionId = OBJECT_MAPPER.readTree(loginBody).get("session_id").asText();

        mockMvc.perform(post("/api/auth/mfa/challenge")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"session_id\":\"" + sessionId + "\",\"mfa_method\":\"email\"}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error_code").value("MFA_DELIVERY_FAILED"))
                .andExpect(jsonPath("$.retry").value(true))
                .andExpect(jsonPath("$.mfa_options").isArray());
    }

    @Test
    void mfaChallengeInvalidMethodReturns400() throws Exception {
        when(oktaIdxClient.login(eq("x@y.org"), eq("pw")))
                .thenReturn(new IdxLoginResult.MfaRequired("sh", "cv", MFA_BINDINGS));
        String loginBody = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"x@y.org\",\"password\":\"pw\"}"))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        String sessionId = OBJECT_MAPPER.readTree(loginBody).get("session_id").asText();

        mockMvc.perform(post("/api/auth/mfa/challenge")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"session_id\":\"" + sessionId + "\",\"mfa_method\":\"totp\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error_code").value("INVALID_MFA_METHOD"))
                .andExpect(jsonPath("$.mfa_options").isArray());
    }

    @Test
    void invalidUserReturns401() throws Exception {
        when(oktaIdxClient.login(eq("invalid"), eq("x")))
                .thenReturn(new IdxLoginResult.Failure(IdxLoginResult.FailureKind.INVALID_CREDENTIALS));

        mockMvc.perform(post("/api/auth/login")
                        .header("X-Forwarded-For", "10.0.0.12")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"invalid\",\"password\":\"x\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value("error"))
                .andExpect(jsonPath("$.error_code").value("INVALID_CREDENTIALS"))
                .andExpect(jsonPath("$.retry").value(true));
    }

    @Test
    void mfaChallengeReturnsMfaSentEmail() throws Exception {
        when(oktaIdxClient.login(eq("email.user@hospital.org"), eq("pw")))
                .thenReturn(new IdxLoginResult.MfaRequired("stub-state-handle", "stub-code-verifier", MFA_BINDINGS));
        when(oktaIdxClient.challengeAuthenticator(eq("stub-state-handle"), any(MfaOptionBinding.class)))
                .thenReturn(new IdxChallengeResult.Success("new-state-handle", "Verification code sent to your email."));

        String loginBody = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"email.user@hospital.org\",\"password\":\"pw\"}"))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        String sessionId = OBJECT_MAPPER.readTree(loginBody).get("session_id").asText();

        mockMvc.perform(post("/api/auth/mfa/challenge")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"session_id\":\"" + sessionId + "\",\"mfa_method\":\"email\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("mfa_sent"))
                .andExpect(jsonPath("$.mfa_method").value("email"))
                .andExpect(jsonPath("$.message").value("Verification code sent to your email."));
    }

    @Test
    void mfaChallengeResendWithoutPriorChallengeReturns400() throws Exception {
        when(oktaIdxClient.login(eq("resend@org"), eq("pw")))
                .thenReturn(new IdxLoginResult.MfaRequired("sh-resend", "cv", MFA_BINDINGS));

        String loginBody = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"resend@org\",\"password\":\"pw\"}"))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        String sessionId = OBJECT_MAPPER.readTree(loginBody).get("session_id").asText();

        mockMvc.perform(post("/api/auth/mfa/challenge")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"session_id\":\"" + sessionId + "\",\"mfa_method\":\"sms\",\"resend\":true}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error_code").value("NO_ACTIVE_CHALLENGE"))
                .andExpect(jsonPath("$.retry").value(false));
    }

    @Test
    void mfaChallengeResendWrongActiveFactorReturns400() throws Exception {
        when(oktaIdxClient.login(eq("wrongfactor@org"), eq("pw")))
                .thenReturn(new IdxLoginResult.MfaRequired("sh-wrong-factor", "cv", MFA_BINDINGS));
        when(oktaIdxClient.challengeAuthenticator(eq("sh-wrong-factor"), any(MfaOptionBinding.class)))
                .thenReturn(new IdxChallengeResult.Success("sh-after-sms", "Verification code sent to +1 *** 1234."));

        String loginBody = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"wrongfactor@org\",\"password\":\"pw\"}"))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        String sessionId = OBJECT_MAPPER.readTree(loginBody).get("session_id").asText();

        mockMvc.perform(post("/api/auth/mfa/challenge")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"session_id\":\"" + sessionId + "\",\"mfa_method\":\"sms\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("mfa_sent"));

        mockMvc.perform(post("/api/auth/mfa/challenge")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"session_id\":\"" + sessionId + "\",\"mfa_method\":\"email\",\"resend\":true}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error_code").value("NO_ACTIVE_CHALLENGE"))
                .andExpect(jsonPath("$.retry").value(false));

        verify(oktaIdxClient, never()).resendChallenge(any());
    }

    @Test
    void mfaChallengeResendReturnsMfaResent() throws Exception {
        when(oktaIdxClient.login(eq("resent@org"), eq("pw")))
                .thenReturn(new IdxLoginResult.MfaRequired("sh-initial", "cv", MFA_BINDINGS));
        when(oktaIdxClient.challengeAuthenticator(eq("sh-initial"), any(MfaOptionBinding.class)))
                .thenReturn(new IdxChallengeResult.Success("sh-after-challenge", "Verification code sent to +1 *** 1234."));
        when(oktaIdxClient.resendChallenge(eq("sh-after-challenge")))
                .thenReturn(new IdxChallengeResult.Success("sh-after-resend", "Verification code sent to +1 *** 1234."));

        String loginBody = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"resent@org\",\"password\":\"pw\"}"))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        String sessionId = OBJECT_MAPPER.readTree(loginBody).get("session_id").asText();

        mockMvc.perform(post("/api/auth/mfa/challenge")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"session_id\":\"" + sessionId + "\",\"mfa_method\":\"sms\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("mfa_sent"));

        mockMvc.perform(post("/api/auth/mfa/challenge")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"session_id\":\"" + sessionId + "\",\"mfa_method\":\"sms\",\"resend\":true}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("mfa_resent"))
                .andExpect(jsonPath("$.mfa_method").value("sms"))
                .andExpect(jsonPath("$.message").value("New verification code sent to +1 XXX-XXX-1234."));
    }

    @Test
    void mfaChallengeResendRateLimitedReturns429() throws Exception {
        when(oktaIdxClient.login(eq("ratelimit@org"), eq("pw")))
                .thenReturn(new IdxLoginResult.MfaRequired("sh-initial", "cv", MFA_BINDINGS));
        when(oktaIdxClient.challengeAuthenticator(eq("sh-initial"), any(MfaOptionBinding.class)))
                .thenReturn(new IdxChallengeResult.Success("sh-after-challenge", "Verification code sent to +1 XXX-XXX-1234."));
        when(oktaIdxClient.resendChallenge(eq("sh-after-challenge")))
                .thenReturn(new IdxChallengeResult.DeliveryRateLimited(
                        "An SMS message was recently sent. Please wait 30 seconds before trying again."));

        String loginBody = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"ratelimit@org\",\"password\":\"pw\"}"))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        String sessionId = OBJECT_MAPPER.readTree(loginBody).get("session_id").asText();

        mockMvc.perform(post("/api/auth/mfa/challenge")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"session_id\":\"" + sessionId + "\",\"mfa_method\":\"sms\"}"))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/auth/mfa/challenge")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"session_id\":\"" + sessionId + "\",\"mfa_method\":\"sms\",\"resend\":true}"))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.error_code").value("TOO_MANY_REQUESTS"))
                .andExpect(jsonPath("$.message")
                        .value("An SMS message was recently sent. Please wait 30 seconds before trying again."))
                .andExpect(jsonPath("$.retry").value(true))
                .andExpect(jsonPath("$.mfa_options").isArray())
                .andExpect(jsonPath("$.mfa_options.length()").value(2))
                .andExpect(jsonPath("$.mfa_options[0].type").value("email"))
                .andExpect(jsonPath("$.mfa_options[1].type").value("sms"));
    }

    @Test
    void mfaChallengeEmailResendRateLimitedReturns429() throws Exception {
        when(oktaIdxClient.login(eq("emailratelimit@org"), eq("pw")))
                .thenReturn(new IdxLoginResult.MfaRequired("sh-initial", "cv", MFA_BINDINGS));
        when(oktaIdxClient.challengeAuthenticator(eq("sh-initial"), any(MfaOptionBinding.class)))
                .thenReturn(new IdxChallengeResult.Success("sh-after-challenge", "Verification code sent to your email."));
        when(oktaIdxClient.resendChallenge(eq("sh-after-challenge")))
                .thenReturn(new IdxChallengeResult.DeliveryRateLimited(
                        "An email was recently sent. Please wait 5 seconds before trying again."));

        String loginBody = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"emailratelimit@org\",\"password\":\"pw\"}"))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        String sessionId = OBJECT_MAPPER.readTree(loginBody).get("session_id").asText();

        mockMvc.perform(post("/api/auth/mfa/challenge")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"session_id\":\"" + sessionId + "\",\"mfa_method\":\"email\"}"))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/auth/mfa/challenge")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"session_id\":\"" + sessionId + "\",\"mfa_method\":\"email\",\"resend\":true}"))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.error_code").value("TOO_MANY_REQUESTS"))
                .andExpect(jsonPath("$.message")
                        .value("An email was recently sent. Please wait 5 seconds before trying again."))
                .andExpect(jsonPath("$.retry").value(true))
                .andExpect(jsonPath("$.mfa_options").isArray())
                .andExpect(jsonPath("$.mfa_options.length()").value(2));
    }

    @Test
    void mfaChallengeResendGenericOktaMessageUsesSessionHint() throws Exception {
        when(oktaIdxClient.login(eq("generic@org"), eq("pw")))
                .thenReturn(new IdxLoginResult.MfaRequired("sh-initial", "cv", MFA_BINDINGS));
        when(oktaIdxClient.challengeAuthenticator(eq("sh-initial"), any(MfaOptionBinding.class)))
                .thenReturn(new IdxChallengeResult.Success("sh-after-challenge", "Verification code sent to +1 XXX-XXX-1234."));
        when(oktaIdxClient.resendChallenge(eq("sh-after-challenge")))
                .thenReturn(new IdxChallengeResult.Success("sh-after-resend", "New verification code sent."));

        String loginBody = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"generic@org\",\"password\":\"pw\"}"))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        String sessionId = OBJECT_MAPPER.readTree(loginBody).get("session_id").asText();

        mockMvc.perform(post("/api/auth/mfa/challenge")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"session_id\":\"" + sessionId + "\",\"mfa_method\":\"sms\"}"))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/auth/mfa/challenge")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"session_id\":\"" + sessionId + "\",\"mfa_method\":\"sms\",\"resend\":true}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("mfa_resent"))
                .andExpect(jsonPath("$.message").value("New verification code sent to +1 XXX-XXX-1234."));
    }

    @Test
    void mfaChallengeOktaSessionExpiredReturns401() throws Exception {
        when(oktaIdxClient.login(eq("expire@org"), eq("pw")))
                .thenReturn(new IdxLoginResult.MfaRequired("sh-expire", "cv", MFA_BINDINGS));
        when(oktaIdxClient.challengeAuthenticator(eq("sh-expire"), any(MfaOptionBinding.class)))
                .thenReturn(new IdxChallengeResult.SessionExpired());

        String loginBody = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"expire@org\",\"password\":\"pw\"}"))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        String sessionId = OBJECT_MAPPER.readTree(loginBody).get("session_id").asText();

        mockMvc.perform(post("/api/auth/mfa/challenge")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"session_id\":\"" + sessionId + "\",\"mfa_method\":\"sms\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error_code").value("SESSION_EXPIRED"))
                .andExpect(jsonPath("$.retry").value(false));
    }

    @Test
    void mfaChallengeAuthServiceUnavailableReturns422() throws Exception {
        when(oktaIdxClient.login(eq("svc@fail.org"), eq("pw")))
                .thenReturn(new IdxLoginResult.MfaRequired("sh-svc", "cv", MFA_BINDINGS));
        doThrow(new AuthServiceUnavailableException())
                .when(oktaIdxClient).challengeAuthenticator(eq("sh-svc"), any(MfaOptionBinding.class));

        String loginBody = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"svc@fail.org\",\"password\":\"pw\"}"))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        String sessionId = OBJECT_MAPPER.readTree(loginBody).get("session_id").asText();

        mockMvc.perform(post("/api/auth/mfa/challenge")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"session_id\":\"" + sessionId + "\",\"mfa_method\":\"sms\"}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error_code").value("MFA_DELIVERY_FAILED"))
                .andExpect(jsonPath("$.retry").value(true))
                .andExpect(jsonPath("$.mfa_options").isArray());
    }

    @Test
    void mfaChallengeMissingSessionIdReturns400InvalidRequest() throws Exception {
        mockMvc.perform(post("/api/auth/mfa/challenge")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"mfa_method\":\"sms\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value("400"))
                .andExpect(jsonPath("$.error_code").value("INVALID_REQUEST"))
                .andExpect(jsonPath("$.message").value("Missing required fields: session_id, mfa_method"))
                .andExpect(jsonPath("$.retry").value(false));
    }

    @Test
    void mfaChallengeBlankMfaMethodReturns400InvalidRequest() throws Exception {
        mockMvc.perform(post("/api/auth/mfa/challenge")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"session_id\":\"edge-sess-test\",\"mfa_method\":\"\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value("400"))
                .andExpect(jsonPath("$.error_code").value("INVALID_REQUEST"))
                .andExpect(jsonPath("$.message").value("Missing required fields: session_id, mfa_method"))
                .andExpect(jsonPath("$.retry").value(false));
    }

    @Test
    void mfaChallengeMalformedJsonReturns400InvalidRequest() throws Exception {
        mockMvc.perform(post("/api/auth/mfa/challenge")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{not-json"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value("400"))
                .andExpect(jsonPath("$.error_code").value("INVALID_REQUEST"))
                .andExpect(jsonPath("$.message").value("Missing required fields: session_id, mfa_method"))
                .andExpect(jsonPath("$.retry").value(false));
    }

    @Test
    void mfaChallengeInvalidResendValueReturns400InvalidRequest() throws Exception {
        mockMvc.perform(post("/api/auth/mfa/challenge")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(
                                "{\"session_id\":\"edge-sess-test\",\"mfa_method\":\"email\",\"resend\":\"tru\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value("400"))
                .andExpect(jsonPath("$.error_code").value("INVALID_REQUEST"))
                .andExpect(jsonPath("$.message").value("Invalid resend value; must be true or false."))
                .andExpect(jsonPath("$.retry").value(false));
    }

    @Test
    void mfaVerifyReturnsAuthenticated() throws Exception {
        when(oktaIdxClient.login(eq("verify@hospital.org"), eq("pw")))
                .thenReturn(new IdxLoginResult.MfaRequired("sh-verify", "stub-code-verifier", MFA_BINDINGS));
        when(oktaIdxClient.answerChallenge(eq("sh-verify"), eq("483921")))
                .thenReturn(new IdxMfaAnswerResult.Success("interaction-code-1", null, null));
        when(oktaIdxClient.exchangeInteractionCode(eq("interaction-code-1"), eq("stub-code-verifier"), isNull()))
                .thenReturn(new OktaTokenBundle("okta-access", "okta-id", "Bearer", 3600));
        when(clpAuthExchangeClient.exchangeOktaIdTokenForCognitoSession(eq("okta-id")))
                .thenReturn(MfaVerifySuccessResponse.builder()
                        .status("authenticated")
                        .accessToken("cognito-access")
                        .idToken("cognito-id")
                        .tokenType("Bearer")
                        .expiresIn(3600L)
                        .refreshToken("cognito-refresh")
                        .build());

        String loginBody = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"verify@hospital.org\",\"password\":\"pw\"}"))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        String sessionId = OBJECT_MAPPER.readTree(loginBody).get("session_id").asText();

        mockMvc.perform(post("/api/auth/mfa/verify")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"session_id\":\"" + sessionId + "\",\"mfa_code\":\"483921\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("authenticated"))
                .andExpect(jsonPath("$.access_token").value("cognito-access"))
                .andExpect(jsonPath("$.id_token").value("cognito-id"))
                .andExpect(jsonPath("$.token_type").value("Bearer"))
                .andExpect(jsonPath("$.expires_in").value(3600))
                .andExpect(jsonPath("$.refresh_token").value("cognito-refresh"));

        verify(clpAuthExchangeClient).exchangeOktaIdTokenForCognitoSession("okta-id");
    }

    @Test
    void mfaVerifyWrongCodeReturns401WithAttemptsRemaining() throws Exception {
        when(oktaIdxClient.login(eq("wrong@hospital.org"), eq("pw")))
                .thenReturn(new IdxLoginResult.MfaRequired("sh-wrong", "cv-w", MFA_BINDINGS));
        when(oktaIdxClient.answerChallenge(eq("sh-wrong"), eq("000000")))
                .thenReturn(new IdxMfaAnswerResult.WrongPasscode(null));

        String loginBody = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"wrong@hospital.org\",\"password\":\"pw\"}"))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        String sessionId = OBJECT_MAPPER.readTree(loginBody).get("session_id").asText();

        mockMvc.perform(post("/api/auth/mfa/verify")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"session_id\":\"" + sessionId + "\",\"mfa_code\":\"000000\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error_code").value("INVALID_MFA_CODE"))
                .andExpect(jsonPath("$.attempts_remaining").value(4))
                .andExpect(jsonPath("$.retry").value(true));
    }

    @Test
    void mfaVerifyUnknownSessionReturns401SessionExpired() throws Exception {
        mockMvc.perform(post("/api/auth/mfa/verify")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"session_id\":\"edge-sess-nonexistent\",\"mfa_code\":\"123456\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error_code").value("SESSION_EXPIRED"));
    }

    @Test
    void mfaVerifyMissingFieldsReturns400() throws Exception {
        mockMvc.perform(post("/api/auth/mfa/verify")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"session_id\":\"edge-sess-x\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Missing required fields: session_id, mfa_code"));
    }
}
