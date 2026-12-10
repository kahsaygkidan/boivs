//package com.dashenbanksc.jemlasystem.config;
//
//import jakarta.servlet.FilterChain;
//import jakarta.servlet.ServletException;
//import jakarta.servlet.http.HttpServletRequest;
//import jakarta.servlet.http.HttpServletResponse;
//import org.slf4j.Logger;
//import org.slf4j.LoggerFactory;
//import org.springframework.beans.factory.annotation.Value;
//import org.springframework.stereotype.Component;
//import org.springframework.web.filter.OncePerRequestFilter;
//
//import java.io.IOException;
//import java.net.URI;
//import java.util.Arrays;
//import java.util.List;
//import java.util.Locale;
//
//@Component
//public class HostHeaderValidationFilter extends OncePerRequestFilter {
//
//    private static final Logger log = LoggerFactory.getLogger(HostHeaderValidationFilter.class);
//
//    /** Hostnames only. Example: app.allowed-hosts=host1,host2,localhost */
//    @Value("${app.allowed-hosts}")
//    private String allowedHostsRaw;
//
//    private List<String> allowedHosts;
//
//    @Override
//    protected void initFilterBean() {
//        this.allowedHosts = Arrays.stream(allowedHostsRaw.split(","))
//                .map(String::trim)
//                .filter(s -> !s.isEmpty())
//                .map(this::normaliseToHostname)
//                .filter(s -> !s.isEmpty())
//                .distinct()
//                .toList();
//        log.info("HostHeaderValidationFilter initialised with allowed hosts: {}", allowedHosts);
//    }
//
//    private String normaliseToHostname(String raw) {
//        String value = raw.trim();
//        try {
//            if (value.contains("://")) {
//                URI uri = URI.create(value);
//                value = uri.getHost() != null ? uri.getHost() : value;
//            }
//        } catch (IllegalArgumentException ignored) {
//        }
//        int colon = value.indexOf(':');
//        if (colon >= 0) {
//            value = value.substring(0, colon);
//        }
//        return value.toLowerCase(Locale.ROOT);
//    }
//
//    @Override
//    protected void doFilterInternal(HttpServletRequest request,
//                                    HttpServletResponse response,
//                                    FilterChain filterChain) throws ServletException, IOException {
//
//        if (allowedHosts == null || allowedHosts.isEmpty()) {
//            log.error("Host allow-list is empty — rejecting all requests");
//            reject(request, response, "host allow-list not configured");
//            return;
//        }
//
//        String host = request.getHeader("Host");
//        if (host == null || host.isBlank()) {
//            reject(request, response, "missing Host header");
//            return;
//        }
//
//        String hostname = stripPortAndLowercase(host);
//        boolean allowed = allowedHosts.contains(hostname);
//        String forwardedHost = request.getHeader("X-Forwarded-Host");
//        if (allowed && forwardedHost != null && !forwardedHost.isBlank()) {
//            String fh = stripPortAndLowercase(forwardedHost);
//            allowed = allowedHosts.contains(fh);
//        }
//
//        if (!allowed) {
//            reject(request, response, "Host header not allowed: " + host);
//            return;
//        }
//
//        filterChain.doFilter(request, response);
//    }
//
//    private String stripPortAndLowercase(String host) {
//        String value = host.trim().toLowerCase(Locale.ROOT);
//        int colon = value.indexOf(':');
//        return colon >= 0 ? value.substring(0, colon) : value;
//    }
//
//    private void reject(HttpServletRequest request, HttpServletResponse response, String reason)
//            throws IOException {
//        log.warn("Rejected request {} {} from {}: {}",
//                request.getMethod(), request.getRequestURI(),
//                request.getRemoteAddr(), reason);
//        response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
//        response.setContentType("application/json");
//        response.getWriter().write("{\"success\":false,\"message\":\"Invalid request host\"}");
//    }
//}


package com.dashenbanksc.jemlasystem.config;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.Arrays;
import java.util.List;

@Component
public class HostHeaderValidationFilter extends OncePerRequestFilter {

    private static final Logger log = LoggerFactory.getLogger(HostHeaderValidationFilter.class);

    @Value("${app.allowed.hosts:}")
    private List<String> allowedHosts;

    @Value("${app.canonical.host:localhost}")
    private String canonicalHost;

    private final Environment environment;

    public HostHeaderValidationFilter(Environment environment) {
        this.environment = environment;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain filterChain)
            throws ServletException, IOException {

        String host = request.getHeader("Host");

        log.debug("Validating Host header: {}", host);

        if (isDevelopmentEnvironment()) {
            log.info("DEV mode: accepting Host header: {}", host);
            request.setAttribute("canonicalHost", canonicalHost);
            filterChain.doFilter(request, response);
            return;
        }

        if (host == null || !isAllowedHost(host)) {
            log.warn("BLOCKED Host Header Injection - Host: {}, URI: {}, IP: {}",
                    host, request.getRequestURI(), request.getRemoteAddr());

            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            response.setContentType("application/json");
            response.getWriter().write("{\"error\":\"Invalid Host header\",\"status\":400}");
            return;
        }

        request.setAttribute("canonicalHost", canonicalHost);
        filterChain.doFilter(request, response);
    }

    private boolean isAllowedHost(String host) {

        if (allowedHosts == null || allowedHosts.isEmpty()) {
            log.error("No allowed hosts configured!");
            return false;
        }

        String hostWithoutPort = host.split(":")[0];

        return allowedHosts.stream().anyMatch(allowed ->
                allowed.equalsIgnoreCase(host)
                        || allowed.equalsIgnoreCase(hostWithoutPort)
        );
    }

    private boolean isDevelopmentEnvironment() {
        return Arrays.asList(environment.getActiveProfiles())
                .contains("dev") ||
                Arrays.asList(environment.getActiveProfiles())
                        .contains("development");
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String path = request.getRequestURI();
        return path.contains("/actuator/health")
                || path.contains("/public/health");
    }
}

