package com.snnsportmed.edgeapp.service.impl;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.snnsportmed.edgeapp.config.EdgeProperties;
import com.snnsportmed.edgeapp.okta.MfaOptionBinding;
import com.snnsportmed.edgeapp.service.UserAuthenticationSessionService;
import com.snnsportmed.edgeapp.service.UserAuthenticationSessionState;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Service
public class UserAuthenticationSessionServiceImpl implements UserAuthenticationSessionService {

    private final Cache<String, UserAuthenticationSessionState> sessions;

    public UserAuthenticationSessionServiceImpl(EdgeProperties edgeProperties) {
        Duration ttl = resolveSessionTtl(edgeProperties);
        long max = edgeProperties.getSession().getMaxEntries();

        Caffeine<Object, Object> builder = Caffeine.newBuilder().expireAfterWrite(ttl);
        if (max > 0) {
            builder.maximumSize(max);
        }
        this.sessions = builder.build();
    }

    private static Duration resolveSessionTtl(EdgeProperties props) {
        EdgeProperties.Session s = props.getSession();
        Duration explicit = s.getTtl();
        if (explicit != null && !explicit.isNegative() && !explicit.isZero()) {
            return explicit;
        }
        int minutes = s.getTtlMinutes();
        if (minutes <= 0) {
            throw new IllegalStateException(
                    "EDGE_SESSION_TTL_MINUTES must be configured via application.yml");
        }
        return Duration.ofMinutes(minutes);
    }

    @Override
    public String createSession(String stateHandle, String codeVerifier, String username, List<MfaOptionBinding> mfaOptions) {
        String id = "edge-sess-" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        sessions.put(id, new UserAuthenticationSessionState(
                stateHandle, codeVerifier, username, Instant.now(), mfaOptions, 0, false, null));
        return id;
    }

    @Override
    public Optional<UserAuthenticationSessionState> get(String sessionId) {
        return Optional.ofNullable(sessions.getIfPresent(sessionId));
    }

    @Override
    public void remove(String sessionId) {
        sessions.invalidate(sessionId);
    }

    @Override
    public void updateStateAfterChallenge(String sessionId, String newStateHandle, String mfaMethod) {
        UserAuthenticationSessionState cur = sessions.getIfPresent(sessionId);
        if (cur == null) {
            return;
        }
        sessions.put(sessionId, cur.withStateAfterChallenge(newStateHandle, mfaMethod));
    }

    @Override
    public Optional<Integer> incrementFailedMfaAttempts(String sessionId) {
        UserAuthenticationSessionState cur = sessions.getIfPresent(sessionId);
        if (cur == null) {
            return Optional.empty();
        }
        int next = cur.failedMfaAttempts() + 1;
        sessions.put(sessionId, cur.withFailedMfaAttempts(next));
        return Optional.of(next);
    }

    @Override
    public void updateStateAfterMfaAnswer(String sessionId, String newStateHandle) {
        UserAuthenticationSessionState cur = sessions.getIfPresent(sessionId);
        if (cur == null || !StringUtils.hasText(newStateHandle)) {
            return;
        }
        sessions.put(sessionId, cur.withStateHandle(newStateHandle));
    }
}
