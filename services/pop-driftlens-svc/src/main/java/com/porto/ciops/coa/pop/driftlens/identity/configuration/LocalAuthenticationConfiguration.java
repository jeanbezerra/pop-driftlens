package com.porto.ciops.coa.pop.driftlens.identity.configuration;

import com.nimbusds.jose.jwk.source.ImmutableSecret;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.*;
import org.springframework.context.annotation.*;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.core.*;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.*;

import java.io.IOException;
import java.nio.file.Path;

@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(name="driftlens.auth.mode", havingValue="local", matchIfMissing=true)
public class LocalAuthenticationConfiguration {
    @Bean
    LocalKeyMaterial localKeyMaterial(@Value("${driftlens.auth.directory:.security}") Path directory)
            throws IOException {
        return new LocalKeyMaterial(directory);
    }

    @Bean
    PasswordEncoder passwordEncoder() { return new BCryptPasswordEncoder(12); }

    @Bean
    JwtEncoder jwtEncoder(LocalKeyMaterial keys) {
        return new NimbusJwtEncoder(new ImmutableSecret<>(keys.signingKey()));
    }

    @Bean
    @ConditionalOnMissingBean(JwtDecoder.class)
    JwtDecoder localJwtDecoder(LocalKeyMaterial keys,
            @Value("${driftlens.auth.issuer:urn:driftlens}") String issuer,
            @Value("${JWT_AUDIENCE:driftlens}") String audience) {
        var decoder = NimbusJwtDecoder.withSecretKey(keys.signingKey()).macAlgorithm(MacAlgorithm.HS256).build();
        OAuth2TokenValidator<Jwt> requiredClaims = jwt ->
                jwt.getExpiresAt() != null && jwt.getIssuedAt() != null && jwt.getSubject() != null
                        && jwt.getAudience().contains(audience)
                        ? OAuth2TokenValidatorResult.success()
                        : OAuth2TokenValidatorResult.failure(new OAuth2Error("invalid_token"));
        decoder.setJwtValidator(new DelegatingOAuth2TokenValidator<>(
                JwtValidators.createDefaultWithIssuer(issuer), requiredClaims));
        return decoder;
    }
}
