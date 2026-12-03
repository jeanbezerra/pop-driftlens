package com.porto.ciops.coa.pop.driftlens.shared.security.configuration;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.web.SecurityFilterChain;

import java.util.ArrayList;

@Configuration
@EnableMethodSecurity
public class SecurityConfiguration {

    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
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
                                        r ->
                                                authorities.add(
                                                        new SimpleGrantedAuthority("ROLE_" + r)));
                    return new ArrayList<>(authorities);
                });
        return http.csrf(c -> c.disable())
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(
                        a ->
                                a.requestMatchers("/actuator/health", "/actuator/health/**")
                                        .permitAll()
                                        .requestMatchers("/actuator/**")
                                        .hasRole("ADMIN")
                                        .requestMatchers(HttpMethod.GET, "/api/**")
                                        .hasAnyRole("READER", "OPERATOR", "ADMIN")
                                        .requestMatchers("/api/**")
                                        .hasAnyRole("OPERATOR", "ADMIN")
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
                                                        problem(response, 403, "Access denied")))
                .oauth2ResourceServer(
                        o ->
                                o.jwt(j -> j.jwtAuthenticationConverter(converter))
                                        .authenticationEntryPoint(
                                                (request, response, failure) ->
                                                        problem(
                                                                response,
                                                                401,
                                                                "Authentication required"))
                                        .accessDeniedHandler(
                                                (request, response, failure) ->
                                                        problem(response, 403, "Access denied")))
                .build();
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
