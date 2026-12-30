package com.backhaulx.common.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.backhaulx.common.dto.HealthResponse;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.FilterType;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

/**
 * Web-slice test for {@link HealthController}.
 *
 * <p>{@code @WebMvcTest} loads only the web layer (no DataSource, JPA, or Flyway),
 * proving that {@code GET /api/v1/health} works independently of MySQL connectivity.
 */
@WebMvcTest(
        controllers = HealthController.class,
        excludeFilters = @ComponentScan.Filter(
                type = FilterType.ASSIGNABLE_TYPE,
                classes = com.backhaulx.security.JwtAuthenticationFilter.class
        )
)
@AutoConfigureMockMvc(addFilters = false)
@ActiveProfiles("test")
class HealthControllerTest {

    private static final Instant FIXED_TIME = Instant.parse("2026-12-27T17:30:00Z");

    @Autowired
    private MockMvc mockMvc;

    @TestConfiguration
    static class FixedClockTestConfig {
        @Bean
        Clock testClock() {
            return Clock.fixed(FIXED_TIME, ZoneOffset.UTC);
        }
    }

    @Test
    void checkHealth_returnsUpStatusAndMetadataWithoutDatabase() throws Exception {
        mockMvc.perform(get("/api/v1/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"))
                .andExpect(jsonPath("$.service").value("backhaulx-backend"))
                .andExpect(jsonPath("$.version").value("0.1.0-SNAPSHOT"))
                .andExpect(jsonPath("$.environment").value("test"))
                .andExpect(jsonPath("$.timestamp").value(FIXED_TIME.toString()));
    }

    @Test
    void checkHealth_fallsBackToDefaultEnvironmentWhenNoProfileIsActive() {
        HealthController controller = new HealthController(
                Clock.fixed(FIXED_TIME, ZoneOffset.UTC),
                new MockEnvironment(),
                "backhaulx-backend",
                "0.1.0-SNAPSHOT"
        );

        HealthResponse body = controller.checkHealth().getBody();

        assertThat(body).isNotNull();
        assertThat(body.status()).isEqualTo("UP");
        assertThat(body.environment()).isEqualTo("default");
        assertThat(body.timestamp()).isEqualTo(FIXED_TIME);
    }
}

