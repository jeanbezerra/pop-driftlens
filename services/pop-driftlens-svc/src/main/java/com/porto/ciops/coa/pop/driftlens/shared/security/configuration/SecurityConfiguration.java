package com.porto.ciops.coa.pop.driftlens.shared.security.configuration;

import com.porto.ciops.coa.pop.driftlens.identity.service.LocalIdentityService;
import com.porto.ciops.coa.pop.driftlens.shared.security.model.RbacPermissions;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.web.SecurityFilterChain;

import java.util.ArrayList;

@Configuration
@EnableMethodSecurity
public class SecurityConfiguration {

    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http, ObjectProvider<JwtDecoder> decoders,
            ObjectProvider<LocalIdentityService> identities,
            @Value("${driftlens.auth.mode:local}") String mode)
            throws Exception {
        if (!mode.equals("local") && !mode.equals("external")) {
            throw new IllegalArgumentException("AUTH_MODE must be local or external");
        }
        var converter = new JwtAuthenticationConverter();
        converter.setJwtGrantedAuthoritiesConverter(
                jwt -> {
                    var authorities = new ArrayList<SimpleGrantedAuthority>();
                    var roles = jwt.getClaimAsStringList("roles");
                    if (roles != null)
                        roles.stream()
                                .filter(
                                        r ->
                                                r.equals("READER")
                                                        || r.equals("OPERATOR")
                                                        || r.equals("ADMIN"))
                                .forEach(
                                        r -> {
                                                authorities.add(
                                                        new SimpleGrantedAuthority("ROLE_" + r));
                                                RbacPermissions.forRole(r).forEach(p -> authorities.add(
                                                        new SimpleGrantedAuthority("PERM_" + p)));
                                        });
                    return new ArrayList<>(authorities);
                });
        http.csrf(c -> c.disable())
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(
                        a ->
                                a.requestMatchers("/actuator/health", "/actuator/health/**")
                                        .permitAll()
                                        .requestMatchers(HttpMethod.GET, "/", "/index.html", "/swagger-initializer.js",
                                                "/webjars/swagger-ui/**", "/api/v1/openapi")
                                        .permitAll()
                                        .requestMatchers(HttpMethod.POST, "/api/v1/auth/setup", "/api/v1/auth/login")
                                        .permitAll()
                                        .requestMatchers("/api/v1/auth/users", "/api/v1/auth/users/**", "/api/v1/auth/roles")
                                        .hasAuthority("PERM_SECURITY_MANAGE")
                                        .requestMatchers("/api/v1/auth/me", "/api/v1/auth/password", "/api/v1/auth/logout")
                                        .authenticated()
                                        .requestMatchers(HttpMethod.PUT, "/api/v1/kubernetes/environments/*/connection")
                                        .hasAuthority("PERM_ENVIRONMENT_MANAGE")
                                        .requestMatchers("/api/v1/credentials", "/api/v1/credentials/**")
                                        .hasAuthority("PERM_ENVIRONMENT_MANAGE")
                                        .requestMatchers(HttpMethod.GET, "/api/**")
                                        .hasAuthority("PERM_API_READ")
                                        .requestMatchers("/api/v1/environments", "/api/v1/environments/**")
                                        .hasAuthority("PERM_ENVIRONMENT_MANAGE")
                                        .requestMatchers("/api/v1/normalization-policies/**")
                                        .hasAuthority("PERM_NORMALIZATION_MANAGE")
                                        .requestMatchers("/api/v1/assessment-rules", "/api/v1/assessment-rules/**", "/api/v1/assessments/reprocess")
                                        .hasAuthority("PERM_ASSESSMENT_MANAGE")
                                        .requestMatchers("/api/v1/entities/*/deletion-confirmations")
                                        .hasAuthority("PERM_DELETION_CONFIRM")
                                        .requestMatchers("/api/**")
                                        .hasAuthority("PERM_COLLECTION_WRITE")
                                        .anyRequest()
                                        .denyAll())
                .exceptionHandling(
                        e ->
                                e.authenticationEntryPoint(
                                                (request, response, failure) ->
                                                        problem(
                                                                response,
                                                                401,
                                                                "Authentication required"))
                                        .accessDeniedHandler(
                                                (request, response, failure) ->
                                                        problem(response, 403, "Access denied")));
        var decoder = decoders.getIfAvailable();
        var localIdentities = identities.getIfAvailable();
        if (decoder != null) {
            http.oauth2ResourceServer(
                        o ->
                                o.jwt(j -> {
                                            j.decoder(decoder);
                                            if (localIdentities != null) {
                                                j.jwtAuthenticationConverter(localIdentities::authenticate);
                                            } else {
                                                j.jwtAuthenticationConverter(converter);
                                            }
                                        })
                                        .authenticationEntryPoint(
                                                (request, response, failure) ->
                                                        problem(
                                                                response,
                                                                401,
                                                                "Authentication required"))
                                        .accessDeniedHandler(
                                                (request, response, failure) ->
                                                        problem(response, 403, "Access denied")));
        }
        return http.build();
    }

    private void problem(
            jakarta.servlet.http.HttpServletResponse response, int status, String title)
            throws java.io.IOException {
        response.setStatus(status);
        response.setContentType("application/problem+json");
        if (status == 401) response.setHeader("WWW-Authenticate", "Bearer");
        response.getWriter()
                .write(
                        "{\"type\":\"about:blank\",\"status\":"
                                + status
                                + ",\"title\":\""
                                + title
                                + "\"}");
    }
}
