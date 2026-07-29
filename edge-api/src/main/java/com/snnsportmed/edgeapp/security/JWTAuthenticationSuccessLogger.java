package com.snnsportmed.edgeapp.security;

import com.snnsportmed.edgeapp.constants.JwtAuthenticationConstants;
import com.snnsportmed.edgeapp.service.JwtAuthenticationAuditService;
import com.snnsportmed.edgeapp.web.ClientIpResolver;
import jakarta.servlet.http.HttpServletRequest;
import java.time.Instant;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Profile;
import org.springframework.core.convert.converter.Converter;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.stereotype.Component;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;



/**

 * Delegates to the default {@link JwtAuthenticationConverter} and logs each successfully
 * validated JWT (after signature and time claims are accepted).

 */

@Component
@Profile("!test")
public class JWTAuthenticationSuccessLogger implements Converter<Jwt, AbstractAuthenticationToken> {

    private static final Logger log = LoggerFactory.getLogger(JWTAuthenticationSuccessLogger.class);
    private final JwtAuthenticationConverter delegate = new JwtAuthenticationConverter();
    private final JwtAuthenticationAuditService jwtAuthenticationAuditService;

    public JWTAuthenticationSuccessLogger(JwtAuthenticationAuditService jwtAuthenticationAuditService) {
        this.jwtAuthenticationAuditService = jwtAuthenticationAuditService;
    }

    @Override
    public AbstractAuthenticationToken convert(Jwt jwt) {
        AbstractAuthenticationToken authentication = delegate.convert(jwt);

        String ip = "";
        String path = "";
        String userName = JwtUsernameExtractor.fromJwt(jwt);
        ServletRequestAttributes attrs = (ServletRequestAttributes) RequestContextHolder.getRequestAttributes();

        if (attrs != null) {
            HttpServletRequest request = attrs.getRequest();
            String ra = ClientIpResolver.resolve(request);
            String uri = request.getRequestURI();
            ip = ra != null ? ra : "";
            path = uri != null ? uri : "";
        }

        log.info(
                JwtAuthenticationConstants.JwtLogFormat.TOKEN_VALIDATION_SUCCESS,
                ip.isEmpty() ? JwtAuthenticationConstants.JwtLogFormat.MISSING_IP_OR_PATH_PLACEHOLDER : ip,
                path.isEmpty() ? JwtAuthenticationConstants.JwtLogFormat.MISSING_IP_OR_PATH_PLACEHOLDER : path,
                Instant.now());

        jwtAuthenticationAuditService.logBearerValidationSuccess(ip, path, userName);
        return authentication;
    }
}
