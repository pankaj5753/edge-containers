package com.snnsportmed.edgeapp.okta;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.snnsportmed.edgeapp.config.OktaProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.reactive.function.client.WebClient;

import java.lang.reflect.Method;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.mockito.Mockito.mock;

class OktaIdxClientMessageClassificationTest {

    private final ObjectMapper objectMapper = new ObjectMapper();
    private OktaIdxClient client;
    private Method parseIdentifyResponseMethod;
    private Method parseAnswerResponseMethod;
    private Method parseChallengeResponseMethod;

    @BeforeEach
    void setUp() throws Exception {
        client = new OktaIdxClient(mock(WebClient.class), new OktaProperties(), objectMapper);
        parseIdentifyResponseMethod = OktaIdxClient.class.getDeclaredMethod("parseIdentifyResponse", JsonNode.class, String.class);
        parseIdentifyResponseMethod.setAccessible(true);
        parseAnswerResponseMethod = OktaIdxClient.class.getDeclaredMethod("parseAnswerResponse", JsonNode.class);
        parseAnswerResponseMethod.setAccessible(true);
        parseChallengeResponseMethod = OktaIdxClient.class.getDeclaredMethod(
                "parseChallengeResponse", JsonNode.class, MfaOptionBinding.class, int.class, String.class);
        parseChallengeResponseMethod.setAccessible(true);
    }

    @Test
    void parseIdentifyResponse_mapsNestedLockContextToInvalidCredentials() throws Exception {
        JsonNode identifyPayload = objectMapper.readTree("""
                {
                  "messages": {
                    "value": [
                      {
                        "message": "Authentication failed",
                        "class": "ERROR",
                        "i18n": { "key": "errors.E0000004" }
                      }
                    ]
                  },
                  "errorCauses": [
                    { "errorSummary": "Your account is locked due to too many attempts." }
                  ]
                }
                """);

        IdxLoginResult result = invokeParseIdentifyResponse(identifyPayload);

        IdxLoginResult.Failure failure = assertInstanceOf(IdxLoginResult.Failure.class, result);
        assertEquals(IdxLoginResult.FailureKind.INVALID_CREDENTIALS, failure.kind());
    }

    @Test
    void parseIdentifyResponse_keepsInvalidCredentialsWhenNoLockSignal() throws Exception {
        JsonNode identifyPayload = objectMapper.readTree("""
                {
                  "messages": {
                    "value": [
                      {
                        "message": "Authentication failed",
                        "class": "ERROR",
                        "i18n": { "key": "errors.E0000004" }
                      }
                    ]
                  }
                }
                """);

        IdxLoginResult result = invokeParseIdentifyResponse(identifyPayload);

        IdxLoginResult.Failure failure = assertInstanceOf(IdxLoginResult.Failure.class, result);
        assertEquals(IdxLoginResult.FailureKind.INVALID_CREDENTIALS, failure.kind());
    }

    @Test
    void parseIdentifyResponse_mapsUnlockAccountRemediationToInvalidCredentials() throws Exception {
        JsonNode identifyPayload = objectMapper.readTree("""
                {
                  "stateHandle": "02.id.stub",
                  "remediation": {
                    "type": "array",
                    "value": [
                      { "name": "identify", "href": "https://example.okta.com/idp/idx/identify", "method": "POST" },
                      { "name": "unlock-account", "href": "https://example.okta.com/idp/idx/unlock-account", "method": "POST" }
                    ]
                  },
                  "messages": {
                    "type": "array",
                    "value": [
                      {
                        "message": "Authentication failed",
                        "i18n": { "key": "errors.E0000004" },
                        "class": "ERROR"
                      }
                    ]
                  }
                }
                """);

        IdxLoginResult result = invokeParseIdentifyResponse(identifyPayload);

        IdxLoginResult.Failure failure = assertInstanceOf(IdxLoginResult.Failure.class, result);
        assertEquals(IdxLoginResult.FailureKind.INVALID_CREDENTIALS, failure.kind());
    }

    @Test
    void parseChallengeResponse_mapsOktaTooManyRequestsI18nToDeliveryRateLimited() throws Exception {
        JsonNode payload = objectMapper.readTree("""
                {
                  "version": "1.0.0",
                  "stateHandle": "02.id.stub",
                  "messages": {
                    "type": "array",
                    "value": [
                      {
                        "message": "Too many attempts. Try again later.",
                        "i18n": { "key": "oie.tooManyRequests" },
                        "class": "ERROR"
                      }
                    ]
                  }
                }
                """);

        IdxChallengeResult result = invokeParseChallengeResponse(payload);

        IdxChallengeResult.DeliveryRateLimited rateLimited =
                assertInstanceOf(IdxChallengeResult.DeliveryRateLimited.class, result);
        assertEquals("Too many attempts. Try again later.", rateLimited.message());
    }

    @Test
    void parseChallengeResponse_mapsEmailResendCooldownToDeliveryRateLimited() throws Exception {
        JsonNode payload = objectMapper.readTree("""
                {
                  "version": "1.0.0",
                  "stateHandle": "02.id.stub",
                  "messages": {
                    "type": "array",
                    "value": [
                      {
                        "message": "An email was recently sent. Please wait 5 seconds before trying again.",
                        "i18n": { "key": "errors.E0000118" },
                        "class": "ERROR"
                      }
                    ]
                  }
                }
                """);

        IdxChallengeResult result = invokeParseChallengeResponse(payload);

        IdxChallengeResult.DeliveryRateLimited rateLimited =
                assertInstanceOf(IdxChallengeResult.DeliveryRateLimited.class, result);
        assertEquals(
                "An email was recently sent. Please wait 5 seconds before trying again.",
                rateLimited.message());
    }

    @Test
    void parseChallengeResponse_mapsSmsE0000109ToDeliveryRateLimited() throws Exception {
        JsonNode payload = objectMapper.readTree("""
                {
                  "version": "1.0.0",
                  "stateHandle": "02.id.stub",
                  "messages": {
                    "type": "array",
                    "value": [
                      {
                        "message": "An SMS message was recently sent. Please wait 30 seconds before trying again.",
                        "i18n": { "key": "errors.E0000109" },
                        "class": "ERROR"
                      }
                    ]
                  }
                }
                """);

        IdxChallengeResult result = invokeParseChallengeResponse(payload);

        IdxChallengeResult.DeliveryRateLimited rateLimited =
                assertInstanceOf(IdxChallengeResult.DeliveryRateLimited.class, result);
        assertEquals(
                "An SMS message was recently sent. Please wait 30 seconds before trying again.",
                rateLimited.message());
    }

    @Test
    void parseChallengeResponse_mapsSmsMessageSentRecentlyToDeliveryRateLimited() throws Exception {
        JsonNode payload = objectMapper.readTree("""
                {
                  "version": "1.0.0",
                  "stateHandle": "02.id.stub",
                  "messages": {
                    "type": "array",
                    "value": [
                      {
                        "message": "A message was recently sent. Please wait 30 seconds before trying again.",
                        "i18n": { "key": "sms.message_sent_recently" },
                        "class": "ERROR"
                      }
                    ]
                  }
                }
                """);

        IdxChallengeResult result = invokeParseChallengeResponse(payload);

        IdxChallengeResult.DeliveryRateLimited rateLimited =
                assertInstanceOf(IdxChallengeResult.DeliveryRateLimited.class, result);
        assertEquals(
                "A message was recently sent. Please wait 30 seconds before trying again.",
                rateLimited.message());
    }

    @Test
    void parseAnswerResponse_mapsOktaTooManyRequestsI18nToMfaLockedOut() throws Exception {
        JsonNode payload = objectMapper.readTree("""
                {
                  "version": "1.0.0",
                  "stateHandle": "02.id.stub",
                  "messages": {
                    "type": "array",
                    "value": [
                      {
                        "message": "Too many attempts. Try again later.",
                        "i18n": { "key": "oie.tooManyRequests" },
                        "class": "ERROR"
                      }
                    ]
                  }
                }
                """);

        IdxMfaAnswerResult result = invokeParseAnswerResponse(payload);

        assertInstanceOf(IdxMfaAnswerResult.MfaLockedOut.class, result);
    }

    @Test
    void parseIdentifyResponse_emptyMessagesValueArray_fallsThroughToAuthServiceError() throws Exception {
        JsonNode identifyPayload = objectMapper.readTree("""
                {
                  "stateHandle": "02.id.stub",
                  "messages": {
                    "type": "array",
                    "value": []
                  }
                }
                """);

        IdxLoginResult result = invokeParseIdentifyResponse(identifyPayload);

        IdxLoginResult.Failure failure = assertInstanceOf(IdxLoginResult.Failure.class, result);
        assertEquals(IdxLoginResult.FailureKind.AUTH_SERVICE_ERROR, failure.kind());
    }

    @Test
    void parseAnswerResponse_emptyMessagesValueArray_mapsToAuthServiceFailureWhenNoOtherSignals() throws Exception {
        JsonNode payload = objectMapper.readTree("""
                {
                  "version": "1.0.0",
                  "stateHandle": "02.id.stub",
                  "messages": {
                    "type": "array",
                    "value": []
                  }
                }
                """);

        IdxMfaAnswerResult result = invokeParseAnswerResponse(payload);

        assertInstanceOf(IdxMfaAnswerResult.AuthServiceFailure.class, result);
    }

    private IdxLoginResult invokeParseIdentifyResponse(JsonNode root) throws Exception {
        return (IdxLoginResult) parseIdentifyResponseMethod.invoke(client, root, "code-verifier");
    }

    private IdxMfaAnswerResult invokeParseAnswerResponse(JsonNode root) throws Exception {
        return (IdxMfaAnswerResult) parseAnswerResponseMethod.invoke(client, root);
    }

    private IdxChallengeResult invokeParseChallengeResponse(JsonNode root) throws Exception {
        return (IdxChallengeResult) parseChallengeResponseMethod.invoke(client, root, null, 200, "https://test/challenge");
    }
}
