package com.porto.ciops.coa.pop.driftlens.shared.configuration;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

class RuntimeConfigurationTest {
    private final ApplicationContextRunner runner =
            new ApplicationContextRunner()
                    .withInitializer(new ConfigDataApplicationContextInitializer())
                    .withPropertyValues(
                            "DATABASE_URL=jdbc:postgresql://configured-host:5432/pop_db?currentSchema=pop_driftlens_svc",
                            "DATABASE_USER=configured-user",
                            "DATABASE_PASSWORD=test-only-password",
                            "JWT_ISSUER=https://identity.example.test");

    @ParameterizedTest
    @ValueSource(strings = {"dev", "hml", "prd"})
    void profilesKeepSharedSettingsAndAcceptExternalConfiguration(String profile) {
        runner.withPropertyValues("spring.profiles.active=" + profile)
                .run(
                        context -> {
                            assertThat(context).hasNotFailed();
                            var environment = context.getEnvironment();
                            assertThat(environment.getActiveProfiles()).containsExactly(profile);
                            assertThat(environment.getProperty("spring.datasource.url"))
                                    .startsWith("jdbc:postgresql://configured-host:5432/pop_db?");
                            assertThat(environment.getProperty("spring.datasource.username"))
                                    .isEqualTo("configured-user");
                            assertThat(environment.getProperty("spring.flyway.default-schema"))
                                    .isEqualTo("pop_driftlens_svc");
                            assertThat(
                                            environment.getProperty(
                                                    "spring.quartz.properties.org.quartz.jobStore.tablePrefix"))
                                    .isEqualTo("pop_driftlens_svc.QRTZ_");
                            assertThat(environment.getProperty("spring.servlet.encoding.charset"))
                                    .isEqualTo("UTF-8");
                            assertThat(environment.getProperty("spring.mandatory-file-encoding"))
                                    .isEqualTo("UTF-8");
                            if (!profile.equals("dev")) {
                                assertThat(environment.getProperty("spring.config.import"))
                                        .isNull();
                            }
                        });
    }

    @Test
    void localDevelopmentIsTheDefaultProfile() {
        runner.withPropertyValues("spring.profiles.active=")
                .run(
                        context -> {
                            assertThat(context).hasNotFailed();
                            assertThat(context.getEnvironment().getDefaultProfiles())
                                    .containsExactly("dev");
                            assertThat(context.getEnvironment().getProperty("spring.config.import"))
                                    .isEqualTo("optional:file:.env[.properties][encoding=UTF-8]");
                        });
    }

    @Test
    void importedPropertiesPreserveAccentedUtf8Values(@TempDir Path directory) throws IOException {
        Path properties = directory.resolve(".env");
        Files.writeString(
                properties,
                "configuration.display-name=Configuração de homologação\n",
                StandardCharsets.UTF_8);
        runner.withPropertyValues(
                        "spring.profiles.active=dev",
                        "spring.config.import="
                                + properties.toUri()
                                + "[.properties][encoding=UTF-8]")
                .run(
                        context -> {
                            assertThat(context).hasNotFailed();
                            assertThat(
                                            context.getEnvironment()
                                                    .getProperty("configuration.display-name"))
                                    .isEqualTo("Configuração de homologação");
                        });
    }

    @Test
    void localDevelopmentCanResolveJwtConfigurationWithoutIssuer() {
        new ApplicationContextRunner()
                .withInitializer(new ConfigDataApplicationContextInitializer())
                .withPropertyValues("spring.profiles.active=dev", "spring.config.import=")
                .run(context -> assertThat(context.getEnvironment().getProperty(
                        "spring.security.oauth2.resourceserver.jwt.issuer-uri")).isEmpty());
    }

    @ParameterizedTest
    @ValueSource(strings = {"hml", "prd"})
    void deployedProfilesAllowLocalAuthenticationWithoutExternalIssuer(String profile) {
        new ApplicationContextRunner()
                .withInitializer(new ConfigDataApplicationContextInitializer())
                .withPropertyValues("spring.profiles.active=" + profile)
                .run(context -> {
                    assertThat(context.getEnvironment().getProperty("driftlens.auth.mode")).isEqualTo("local");
                    assertThat(context.getEnvironment().getProperty("driftlens.auth.issuer")).isEqualTo("urn:driftlens");
                    assertThat(context.getEnvironment().getProperty(
                            "spring.security.oauth2.resourceserver.jwt.issuer-uri")).isEmpty();
                });
    }

    @Test
    void testsRunWithJava25AndUtf8() {
        assertThat(Runtime.version().feature()).isEqualTo(25);
        assertThat(Charset.defaultCharset()).isEqualTo(StandardCharsets.UTF_8);
    }
}
