package com.porto.ciops.coa.pop.driftlens.support.configuration;

import static org.assertj.core.api.Assertions.*;

import org.junit.jupiter.api.*;
import org.springframework.boot.test.context.*;
import org.springframework.context.annotation.Bean;
import org.springframework.security.oauth2.jwt.JwtDecoder;

import java.util.*;
import java.util.concurrent.*;

@TestConfiguration
public class TestAuthenticationConfiguration {

    @Bean
    JwtDecoder jwtDecoder() {
        return token -> {
            throw new org.springframework.security.oauth2.jwt.JwtException("Test decoder");
        };
    }
}
