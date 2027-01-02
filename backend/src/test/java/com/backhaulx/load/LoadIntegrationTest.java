package com.backhaulx.load;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.backhaulx.user.entity.User;
import com.backhaulx.user.entity.UserRole;
import com.backhaulx.user.repository.UserRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

/**
 * End-to-end Load Request Management tests against {@code backhaulx_test}.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@EnabledIfEnvironmentVariable(named = "RUN_MYSQL_TESTS", matches = "true")
@TestPropertySource(properties = {
        "spring.flyway.enabled=true",
        "spring.jpa.hibernate.ddl-auto=validate",
        "spring.datasource.url=${TEST_DB_URL:jdbc:mysql://localhost:3306/backhaulx_test?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=UTC}"
})
class LoadIntegrationTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private JdbcTemplate jdbcTemplate;
    @Autowired private UserRepository userRepository;
    @Autowired private PasswordEncoder passwordEncoder;

    private final List<Long> userIds = new ArrayList<>();
    private final List<Long> loadIds = new ArrayList<>();

    @AfterEach
    void cleanup() {
        for (Long id : loadIds) {
            jdbcTemplate.update("DELETE FROM load_requests WHERE id = ?", id);
        }
        for (Long id : userIds) {
            jdbcTemplate.update("DELETE FROM users WHERE id = ?", id);
        }
        jdbcTemplate.update("DELETE FROM route_cache WHERE from_lat_r = 26.847 AND to_lat_r = 28.704");
        loadIds.clear();
        userIds.clear();
    }

    @Test
    void fullLoadLifecycleOwnershipPaginationAndOptimisticLockFlow() throws Exception {
        String tag = UUID.randomUUID().toString().replace("-", "").substring(0, 8);
        User shipper1 = seedUser("s1-" + tag, "91" + digits(8), UserRole.SHIPPER);
        User shipper2 = seedUser("s2-" + tag, "92" + digits(8), UserRole.SHIPPER);
        User owner = seedUser("ow-" + tag, "93" + digits(8), UserRole.TRUCK_OWNER);
        User admin = seedUser("ad-" + tag, "94" + digits(8), UserRole.ADMIN);

        String s1Token = login(shipper1.getEmail());
        String s2Token = login(shipper2.getEmail());
        String ownerToken = login(owner.getEmail());
        String adminToken = login(admin.getEmail());

        Instant pickup = Instant.now().plus(2, ChronoUnit.DAYS).truncatedTo(ChronoUnit.SECONDS);
        Instant delivery = pickup.plus(36, ChronoUnit.HOURS);

        String createPayload = """
                {
                  "shipperId": %d,
                  "status": "DELIVERED",
                  "title": "Lucknow Potatoes",
                  "pickupName": "Lucknow",
                  "pickupAddress": "Dubagga Mandi",
                  "pickupLat": 26.846700,
                  "pickupLng": 80.946200,
                  "dropName": "Delhi",
                  "dropAddress": "Azadpur Mandi",
                  "dropLat": 28.704100,
                  "dropLng": 77.102500,
                  "productCategory": "VEGETABLES",
                  "description": "4 sacks fresh potatoes",
                  "weightKg": 200.00,
                  "lengthCm": 100.00,
                  "widthCm": 50.00,
                  "heightCm": 60.00,
                  "perishable": true,
                  "maxTransitHours": 24,
                  "specialHandling": "keep_dry, FRAGILE",
                  "pickupDeadline": "%s",
                  "deliveryDeadline": "%s"
                }
                """.formatted(shipper2.getId(), pickup, delivery);

        // 1. TRUCK_OWNER cannot create or list shipper loads
        mockMvc.perform(post("/api/v1/loads")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createPayload))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/v1/loads/my")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken))
                .andExpect(status().isForbidden());

        // 2. SHIPPER creates load -> ignores spoofed shipperId & status, computes volume & distance
        MvcResult created = mockMvc.perform(post("/api/v1/loads")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + s1Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createPayload))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.shipperId").value(shipper1.getId()))
                .andExpect(jsonPath("$.status").value("OPEN"))
                .andExpect(jsonPath("$.volumeM3").value(0.3))
                .andExpect(jsonPath("$.specialHandling").value("KEEP_DRY,FRAGILE"))
                .andExpect(jsonPath("$.version").value(0))
                .andReturn();
        JsonNode json = objectMapper.readTree(created.getResponse().getContentAsString());
        long loadId = json.get("id").asLong();
        loadIds.add(loadId);
        assertThat(json.toString()).doesNotContain("email").doesNotContain("phone").doesNotContain("passwordHash");

        // 3. Invalid weight & missing fields return 400
        mockMvc.perform(post("/api/v1/loads")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + s1Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"weightKg\": 0}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));

        // 4. Invalid schedule returns 422
        mockMvc.perform(post("/api/v1/loads")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + s1Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createPayload.replace(delivery.toString(), pickup.minus(2, ChronoUnit.HOURS).toString())))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("INVALID_DEADLINES"));

        // 5. GET /my supports status filter, pagination, and safe sort whitelist
        mockMvc.perform(get("/api/v1/loads/my?status=OPEN&page=0&size=10&sortBy=shipperId")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + s1Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[?(@.id == " + loadId + ")]").exists());

        mockMvc.perform(get("/api/v1/loads/my?status=CANCELLED")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + s1Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(0));

        // 6. Ownership checks: Shipper 2 & Truck Owner blocked; Admin allowed
        mockMvc.perform(get("/api/v1/loads/" + loadId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + s2Token))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/loads/" + loadId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/loads/" + loadId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isOk());

        // 7. Update succeeds with matching version; stale version returns 409
        String updatePayload = """
                {
                  "title": "Lucknow Potatoes Updated",
                  "pickupName": "Lucknow",
                  "pickupAddress": "Dubagga Mandi Gate 2",
                  "pickupLat": 26.846700,
                  "pickupLng": 80.946200,
                  "dropName": "Delhi",
                  "dropAddress": "Azadpur Mandi",
                  "dropLat": 28.704100,
                  "dropLng": 77.102500,
                  "productCategory": "VEGETABLES",
                  "description": "5 sacks",
                  "weightKg": 250.00,
                  "volumeM3": 0.400,
                  "perishable": true,
                  "maxTransitHours": 24,
                  "specialHandling": "FRAGILE",
                  "pickupDeadline": "%s",
                  "deliveryDeadline": "%s",
                  "version": 0
                }
                """.formatted(pickup, delivery);
        mockMvc.perform(put("/api/v1/loads/" + loadId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + s1Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(updatePayload))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.weightKg").value(250.0))
                .andExpect(jsonPath("$.version").value(1));

        mockMvc.perform(put("/api/v1/loads/" + loadId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + s1Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(updatePayload))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CONCURRENT_MODIFICATION"));

        // 8. Shipper 2 cannot cancel Shipper 1's load
        mockMvc.perform(patch("/api/v1/loads/" + loadId + "/cancel")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + s2Token))
                .andExpect(status().isForbidden());

        // 9. Cancel preserves record; repeat cancel & update after cancel return 409
        mockMvc.perform(patch("/api/v1/loads/" + loadId + "/cancel")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + s1Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"));

        mockMvc.perform(patch("/api/v1/loads/" + loadId + "/cancel")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + s1Token))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("LOAD_ALREADY_CANCELLED"));

        mockMvc.perform(put("/api/v1/loads/" + loadId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + s1Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(updatePayload))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("LOAD_NOT_EDITABLE"));
    }

    private User seedUser(String prefix, String phone, UserRole role) {
        User u = userRepository.save(new User(
                prefix, prefix + "@example.com", phone,
                passwordEncoder.encode("Password@123"), role
        ));
        userIds.add(u.getId());
        return u;
    }

    private String login(String email) throws Exception {
        MvcResult res = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\",\"password\":\"Password@123\"}"))
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readTree(res.getResponse().getContentAsString()).get("accessToken").asText();
    }

    private static String digits(int count) {
        String d = String.valueOf(Math.abs(UUID.randomUUID().getMostSignificantBits()));
        while (d.length() < count) {
            d = d + "7";
        }
        return d.substring(0, count);
    }
}

