package com.fantasy.lnb.config;

import com.fantasy.lnb.feature.auth.jwt.JwtAuthFilter;
import com.fantasy.lnb.feature.auth.oauth2.OAuth2SuccessHandler;
import com.fantasy.lnb.feature.auth.oauth2.OAuth2UserService;
import com.fantasy.lnb.feature.auth.oauth2.CustomOidcUserService;

import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

@EnableMethodSecurity
@Configuration
@EnableWebSecurity
@RequiredArgsConstructor
public class SecurityConfig {

        private final JwtAuthFilter jwtAuthFilter;
        private final OAuth2SuccessHandler oAuth2SuccessHandler;
        private final OAuth2UserService oAuth2UserService;
        private final CustomOidcUserService customOidcUserService;
        private final RateLimitFilter rateLimitFilter;

        @Value("${app.frontend-url}")
        private String frontendUrl;

        @Bean
        public SecurityFilterChain filterChain(HttpSecurity http) throws Exception {
                http
                                // ── Sin CSRF: API stateless con JWT no lo necesita ──────────────
                                .csrf(AbstractHttpConfigurer::disable)

                                // ── CORS: delegamos a CorsConfig.java ───────────────────────────
                                .cors(cors -> {
                                })

                                // ── Sin sesión HTTP: cada request se autentica por JWT ───────────
                                .sessionManagement(session -> session
                                                .sessionCreationPolicy(SessionCreationPolicy.STATELESS))

                                // ── Rutas públicas vs protegidas ─────────────────────────────────
                                .authorizeHttpRequests(auth -> auth

                                                // Pruebas y procesos manuales, solo ADMIN. Va antes de las públicas porque
                                                // gana la primera regla que coincide (/api/showdown/** es público).
                                                .requestMatchers(
                                                                "/api/showdown/crear-test",
                                                                "/api/mercado/forzar-actualizacion",
                                                                "/api/waivers/test-procesar")
                                                .hasRole("ADMIN")

                                                // ── Rutas completamente públicas ─────────────────────────────
                                                .requestMatchers(
                                                                "/api/auth/login",
                                                                "/api/config",
                                                                "/api/arrepentimiento",
                                                                "/api/nombres-equipo/libre",
                                                                "/login/**",
                                                                "/oauth2/**",
                                                                "/api/webhooks/**",
                                                                "/api/mercado/jugadores",
                                                                "/api/mercado/jugadores/**",
                                                                "/api/lideres/**",
                                                                "/api/ranking/**",
                                                                "/api/torneos",
                                                                "/api/torneos/*/tabla",
                                                                "/api/dt",
                                                                "/api/dt/**",
                                                                "/api/showdown/**",
                                                                "/api/seleccion/**",
                                                                "/api/onboarding/equipos")
                                                .permitAll()

                                                // Jornadas: solo las consultas son públicas. Lo demás (crear, iniciar,
                                                // finalizar, clonar, seeds) modifica datos y es de ADMIN, aunque sea GET:
                                                // una ruta nueva queda cerrada salvo que se la agregue acá.
                                                .requestMatchers(HttpMethod.GET,
                                                                "/api/jornadas",
                                                                "/api/jornadas/activa",
                                                                "/api/jornadas/proxima",
                                                                "/api/jornadas/*/partidos",
                                                                "/api/jornadas/*/estadisticas-jugadores")
                                                .permitAll()

                                                // ── Rutas exclusivas de ADMIN ─────────────────────────────────
                                                .requestMatchers("/api/admin/**", "/api/jornadas/**").hasRole("ADMIN")

                                                // ── Todo lo demás requiere JWT válido (cualquier rol) ─────────
                                                .anyRequest().authenticated())

                                // ── Manejo de excepciones: Devolver 401 en vez de HTML ───────────
                                .exceptionHandling(exc -> exc
                                                .authenticationEntryPoint((request, response, authException) -> {
                                                        response.setStatus(401);
                                                        response.setContentType("application/json");
                                                        response.getWriter().write(
                                                                        "{\"error\": \"Token invalido o revocado\"}");
                                                }))
                                // 💻 Configuración OAuth2 💻💻💻💻💻💻💻💻💻💻💻💻💻💻💻💻💻💻💻💻💻💻💻💻💻💻💻💻💻💻💻💻💻💻💻💻💻💻💻💻💻
                                .oauth2Login(oauth2 -> oauth2
                                                .userInfoEndpoint(endpoint -> endpoint
                                                        .userService(oAuth2UserService)
                                                        .oidcUserService(customOidcUserService)
                                                )
                                                .successHandler(oAuth2SuccessHandler)
                                                .failureHandler((request, response, exception) -> {
                                                        // Redirigimos al frontend con el error
                                                        org.slf4j.LoggerFactory.getLogger(SecurityConfig.class).warn(
                                                                        "[LOGIN-DEBUG] OAuth2 FALLO: {} | mensaje={} | causa={} | jsessionid={}",
                                                                        exception.getClass().getSimpleName(),
                                                                        exception.getMessage(),
                                                                        exception.getCause() == null ? "-" : exception.getCause().toString(),
                                                                        request.getSession(false) != null);
                                                        response.sendRedirect(frontendUrl + "/login?error=" + exception.getMessage());
                                                }))

                                // ── JWT Filter antes del filtro estándar de username/password ────
                                .addFilterBefore(jwtAuthFilter, UsernamePasswordAuthenticationFilter.class)
                                .addFilterBefore(rateLimitFilter, UsernamePasswordAuthenticationFilter.class);

                return http.build();
        }
}