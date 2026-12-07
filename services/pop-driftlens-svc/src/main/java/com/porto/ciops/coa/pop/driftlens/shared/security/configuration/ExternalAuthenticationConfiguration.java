package com.porto.ciops.coa.pop.driftlens.shared.security.configuration;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.*;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.jwt.*;

@Configuration(proxyBeanMethods=false)
@ConditionalOnProperty(name="driftlens.auth.mode", havingValue="external")
public class ExternalAuthenticationConfiguration {
    @Bean
    JwtDecoder externalJwtDecoder(@Value("${JWT_ISSUER:}") String issuer,
            @Value("${JWT_AUDIENCE:driftlens}") String audience) {
        if (issuer.isBlank()) throw new IllegalArgumentException("JWT_ISSUER is required when AUTH_MODE=external");
        NimbusJwtDecoder decoder = JwtDecoders.fromIssuerLocation(issuer);
        decoder.setJwtValidator(new DelegatingOAuth2TokenValidator<>(
                JwtValidators.createDefaultWithIssuer(issuer),
                new JwtClaimValidator<java.util.List<String>>("aud", values -> values != null && values.contains(audience))));
        return decoder;
    }
}
