package com.fantasy.lnb.config;

import com.fantasy.lnb.feature.auth.jwt.JwtAuthFilter;
import com.fantasy.lnb.feature.auth.oauth2.CustomOidcUserService;
import com.fantasy.lnb.feature.auth.oauth2.OAuth2SuccessHandler;
import com.fantasy.lnb.feature.auth.oauth2.OAuth2UserService;
import jakarta.servlet.Filter;
import jakarta.servlet.FilterChain;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpMethod;
import org.springframework.mock.web.MockServletContext;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.test.context.support.TestPropertySourceUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.context.support.AnnotationConfigWebApplicationContext;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Quién puede entrar a cada ruta: las consultas de jornadas son públicas, y lo que
 * modifica jornadas o es de prueba es de ADMIN. El controller es de mentira.
 */
class SecurityConfigTest {

    private AnnotationConfigWebApplicationContext contexto;
    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        contexto = new AnnotationConfigWebApplicationContext();
        contexto.setServletContext(new MockServletContext());
        TestPropertySourceUtils.addInlinedPropertiesToEnvironment(contexto, "app.frontend-url=http://localhost");
        contexto.register(Config.class);
        contexto.refresh();
        mvc = MockMvcBuilders.webAppContextSetup(contexto).apply(springSecurity()).build();
    }

    @AfterEach
    void tearDown() {
        contexto.close();
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "/api/jornadas",
            "/api/jornadas/activa",
            "/api/jornadas/proxima",
            "/api/jornadas/12/partidos",
            "/api/jornadas/12/estadisticas-jugadores",
            "/api/showdown/ABC/ranking",
            "/api/mercado/jugadores"
    })
    void lasConsultasSonPublicas(String ruta) throws Exception {
        mvc.perform(get(ruta)).andExpect(status().isOk());
    }

    @ParameterizedTest
    @CsvSource({
            "GET,   /api/jornadas/fix-h2h",
            "GET,   /api/jornadas/seed-public",
            "GET,   /api/jornadas/seed-partidos-public",
            "POST,  /api/jornadas",
            "POST,  /api/jornadas/clonar-planteles",
            "PATCH, /api/jornadas/12/iniciar",
            "PATCH, /api/jornadas/12/finalizar",
            "POST,  /api/showdown/crear-test",
            "GET,   /api/mercado/forzar-actualizacion",
            "POST,  /api/waivers/test-procesar"
    })
    void loQueModificaDatosEsSoloDeAdmin(String metodo, String ruta) throws Exception {
        HttpMethod http = HttpMethod.valueOf(metodo);

        mvc.perform(request(http, ruta)).andExpect(status().isUnauthorized());
        mvc.perform(request(http, ruta).with(user("dt").roles("USER"))).andExpect(status().isForbidden());
        mvc.perform(request(http, ruta).with(user("admin").roles("ADMIN"))).andExpect(status().isOk());
    }

    @Configuration
    @EnableWebMvc
    @Import({ SecurityConfig.class, ControllerDePrueba.class })
    static class Config {

        @Bean
        JwtAuthFilter jwtAuthFilter() throws Exception {
            return filtroQueDejaPasar(JwtAuthFilter.class);
        }

        @Bean
        RateLimitFilter rateLimitFilter() throws Exception {
            return filtroQueDejaPasar(RateLimitFilter.class);
        }

        @Bean
        OAuth2SuccessHandler oAuth2SuccessHandler() {
            return mock(OAuth2SuccessHandler.class);
        }

        @Bean
        OAuth2UserService oAuth2UserService() {
            return mock(OAuth2UserService.class);
        }

        @Bean
        CustomOidcUserService customOidcUserService() {
            return mock(CustomOidcUserService.class);
        }

        @Bean
        ClientRegistrationRepository clientRegistrationRepository() {
            return mock(ClientRegistrationRepository.class);
        }

        private static <F extends Filter> F filtroQueDejaPasar(Class<F> tipo) throws Exception {
            F filtro = mock(tipo);
            doAnswer(inv -> {
                inv.<FilterChain>getArgument(2).doFilter(inv.getArgument(0), inv.getArgument(1));
                return null;
            }).when(filtro).doFilter(any(), any(), any());
            return filtro;
        }
    }

    @RestController
    static class ControllerDePrueba {

        @RequestMapping("/api/**")
        String ok() {
            return "ok";
        }
    }
}
