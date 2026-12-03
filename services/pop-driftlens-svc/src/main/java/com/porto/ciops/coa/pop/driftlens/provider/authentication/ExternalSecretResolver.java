package com.porto.ciops.coa.pop.driftlens.provider.authentication;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.nio.file.*;

@Component
public class ExternalSecretResolver implements SecretResolver {

    private final Path directory;

    private final org.springframework.core.env.Environment environment;

    public ExternalSecretResolver(
            @Value("${driftlens.secret-directory}") String directory,
            org.springframework.core.env.Environment environment) {
        this.directory = Path.of(directory).toAbsolutePath().normalize();
        this.environment = environment;
    }

    public String resolve(String reference) {
        try {
            String secret;
            if (reference.matches("env:[A-Z][A-Z0-9_]{0,100}"))
                secret = environment.getProperty(reference.substring(4));
            else if (reference.matches("file:[a-zA-Z0-9_-]{1,100}")) {
                Path file = directory.resolve(reference.substring(5)).toRealPath();
                if (!file.startsWith(directory.toRealPath()) || Files.size(file) > 16384)
                    throw new IllegalArgumentException();
                secret = Files.readString(file).strip();
            } else throw new IllegalArgumentException();
            if (secret == null
                    || secret.isBlank()
                    || secret.contains("\n")
                    || secret.contains("\r")) throw new IllegalArgumentException();
            return secret;
        } catch (Exception e) {
            throw new IllegalStateException("SECRET_UNAVAILABLE");
        }
    }
}
