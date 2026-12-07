package com.porto.ciops.coa.pop.driftlens.shared.security.configuration;

import static org.assertj.core.api.Assertions.*;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

class ExternalAuthenticationConfigurationTest {
    @Test
    void externalModeRequiresAnIssuer() {
        new ApplicationContextRunner().withUserConfiguration(ExternalAuthenticationConfiguration.class)
                .withPropertyValues("driftlens.auth.mode=external", "JWT_ISSUER=")
                .run(context -> assertThat(context.getStartupFailure())
                        .hasRootCauseMessage("JWT_ISSUER is required when AUTH_MODE=external"));
    }
}
