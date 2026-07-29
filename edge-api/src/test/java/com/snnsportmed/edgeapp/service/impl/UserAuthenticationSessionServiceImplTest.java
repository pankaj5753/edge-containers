package com.snnsportmed.edgeapp.service.impl;

import com.snnsportmed.edgeapp.config.EdgeProperties;
import com.snnsportmed.edgeapp.okta.MfaOptionBinding;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("User authentication session service")
class UserAuthenticationSessionServiceImplTest {

    private final UserAuthenticationSessionServiceImpl sessionService =
            new UserAuthenticationSessionServiceImpl(sessionProperties());

    private static EdgeProperties sessionProperties() {
        EdgeProperties props = new EdgeProperties();
        props.getSession().setTtlMinutes(5);
        return props;
    }

    @Test
    @DisplayName("get returns empty for unknown session id")
    void get_unknownId_returnsEmpty() {
        assertThat(sessionService.get("edge-sess-ffffffffffff")).isEmpty();
    }

    @Test
    @DisplayName("get returns empty after TTL expires")
    void get_expiredSession_returnsEmpty() throws Exception {
        EdgeProperties props = new EdgeProperties();
        props.getSession().setTtl(Duration.ofMillis(100));
        UserAuthenticationSessionServiceImpl shortTtlService =
                new UserAuthenticationSessionServiceImpl(props);

        String id = shortTtlService.createSession("st", "cv", "u@x.com", List.of());
        assertThat(shortTtlService.get(id)).isPresent();

        Thread.sleep(250);

        assertThat(shortTtlService.get(id)).isEmpty();
    }

    @Test
    @DisplayName("createSession returns edge-sess id and get retrieves state")
    void createAndGet() {
        String id = sessionService.createSession("state-1", "verifier-1", "user@hospital.org", List.of());

        assertThat(id).startsWith("edge-sess-");
        assertThat(sessionService.get(id)).isPresent();
        assertThat(sessionService.get(id).orElseThrow().username()).isEqualTo("user@hospital.org");
        assertThat(sessionService.get(id).orElseThrow().stateHandle()).isEqualTo("state-1");
        assertThat(sessionService.get(id).orElseThrow().codeVerifier()).isEqualTo("verifier-1");
    }

    @Test
    @DisplayName("remove drops session")
    void remove() {
        String id = sessionService.createSession("s", "v", "u", List.of());
        sessionService.remove(id);
        assertThat(sessionService.get(id)).isEmpty();
    }

    @Test
    @DisplayName("updateStateAfterChallenge replaces Okta state handle only")
    void updateStateAfterChallenge_replacesStateHandle() {
        List<MfaOptionBinding> bindings = List.of(
                new MfaOptionBinding("sms", "SMS", "*", Map.of("id", "x", "methodType", "sms")));
        String id = sessionService.createSession("old-handle", "cv", "user@org", bindings);

        sessionService.updateStateAfterChallenge(id, "new-handle", "sms");

        assertThat(sessionService.get(id)).isPresent();
        assertThat(sessionService.get(id).orElseThrow().stateHandle()).isEqualTo("new-handle");
        assertThat(sessionService.get(id).orElseThrow().codeVerifier()).isEqualTo("cv");
        assertThat(sessionService.get(id).orElseThrow().username()).isEqualTo("user@org");
        assertThat(sessionService.get(id).orElseThrow().mfaOptions()).isEqualTo(bindings);
        assertThat(sessionService.get(id).orElseThrow().failedMfaAttempts()).isZero();
        assertThat(sessionService.get(id).orElseThrow().mfaChallengeInitiated()).isTrue();
        assertThat(sessionService.get(id).orElseThrow().activeMfaMethod()).isEqualTo("sms");
    }

    @Test
    @DisplayName("updateStateAfterChallenge no-op when session id unknown")
    void updateStateAfterChallenge_unknownId_noOp() {
        sessionService.updateStateAfterChallenge("edge-sess-nonexistent", "any", "sms");
        assertThat(sessionService.get("edge-sess-nonexistent")).isEmpty();
    }
}
