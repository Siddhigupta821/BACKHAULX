package com.backhaulx.trip;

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
import java.time.LocalDate;
import java.time.ZoneOffset;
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
 * End-to-end Truck & Trip Management tests against {@code backhaulx_test}.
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
class TruckTripIntegrationTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private JdbcTemplate jdbcTemplate;
    @Autowired private UserRepository userRepository;
    @Autowired private PasswordEncoder passwordEncoder;

    private final List<Long> userIds = new ArrayList<>();
    private final List<Long> truckIds = new ArrayList<>();
    private final List<Long> tripIds = new ArrayList<>();

    @AfterEach
    void cleanup() {
        for (Long id : tripIds) {
            jdbcTemplate.update("DELETE FROM trips WHERE id = ?", id);
        }
        for (Long id : truckIds) {
            jdbcTemplate.update("DELETE FROM trucks WHERE id = ?", id);
        }
        for (Long id : userIds) {
            jdbcTemplate.update("DELETE FROM users WHERE id = ?", id);
        }
        jdbcTemplate.update("DELETE FROM route_cache WHERE from_lat_r = 26.847 AND to_lat_r = 28.704");
        tripIds.clear();
        truckIds.clear();
        userIds.clear();
    }

    @Test
    void fullTruckVerificationTripLifecycleSearchAndOptimisticLockFlow() throws Exception {
        String tag = UUID.randomUUID().toString().replace("-", "").substring(0, 8);
        User owner1 = seedUser("owner1-" + tag, "91" + digits(8), UserRole.TRUCK_OWNER);
        User owner2 = seedUser("owner2-" + tag, "92" + digits(8), UserRole.TRUCK_OWNER);
        User shipper = seedUser("shipper-" + tag, "93" + digits(8), UserRole.SHIPPER);
        User admin = seedUser("admin-" + tag, "94" + digits(8), UserRole.ADMIN);

        String owner1Token = login(owner1.getEmail());
        String owner2Token = login(owner2.getEmail());
        String shipperToken = login(shipper.getEmail());
        String adminToken = login(admin.getEmail());

        String regNo = "UP32 TT " + tag.substring(0, 4).toUpperCase();
        String registerPayload = """
                {
                  "ownerId": %d,
                  "verificationStatus": "VERIFIED",
                  "registrationNumber": "%s",
                  "vehicleCategory": "LCV",
                  "maxWeightKg": 2000.00,
                  "maxVolumeM3": 12.000,
                  "allowedCargoCategories": "VEGETABLES,GRAINS"
                }
                """.formatted(owner2.getId(), regNo);

        // 1. SHIPPER cannot register a truck
        mockMvc.perform(post("/api/v1/trucks")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + shipperToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(registerPayload))
                .andExpect(status().isForbidden());

        // 2. Owner 1 registers truck -> ignores spoofed ownerId and verificationStatus
        MvcResult truckRes = mockMvc.perform(post("/api/v1/trucks")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + owner1Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(registerPayload))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.ownerId").value(owner1.getId()))
                .andExpect(jsonPath("$.verificationStatus").value("PENDING"))
                .andExpect(jsonPath("$.availabilityStatus").value("AVAILABLE"))
                .andReturn();
        long truckId = objectMapper.readTree(truckRes.getResponse().getContentAsString()).get("id").asLong();
        truckIds.add(truckId);

        // 3. Duplicate registration rejected
        mockMvc.perform(post("/api/v1/trucks")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + owner1Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(registerPayload))
                .andExpect(status().isConflict());

        // 4. Unverified truck cannot publish a trip
        Instant departure = Instant.now().plus(3, ChronoUnit.DAYS).truncatedTo(ChronoUnit.SECONDS);
        Instant arrival = departure.plus(12, ChronoUnit.HOURS);
        String tripPayload = """
                {
                  "truckId": %d,
                  "originName": "Lucknow",
                  "originLat": 26.846700,
                  "originLng": 80.946200,
                  "destinationName": "Delhi",
                  "destinationLat": 28.704100,
                  "destinationLng": 77.102500,
                  "maxDeviationKm": 60.00,
                  "maxWeightKg": 1500.00,
                  "maxVolumeM3": 10.000,
                  "departureTime": "%s",
                  "estimatedArrivalTime": "%s",
                  "returnTrip": true,
                  "notes": "Return trip via Kanpur"
                }
                """.formatted(truckId, departure, arrival);

        mockMvc.perform(post("/api/v1/trips")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + owner1Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(tripPayload))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("TRUCK_NOT_VERIFIED"));

        // 5. Owner cannot self-verify; ADMIN lists pending & verifies
        mockMvc.perform(patch("/api/v1/admin/trucks/" + truckId + "/verify")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + owner1Token))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/v1/admin/trucks/pending")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[?(@.id == " + truckId + ")]").exists());

        mockMvc.perform(patch("/api/v1/admin/trucks/" + truckId + "/verify")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.verificationStatus").value("VERIFIED"));

        // 6. Owner 2 & Shipper cannot publish using Owner 1's truck
        mockMvc.perform(post("/api/v1/trips")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + owner2Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(tripPayload))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/api/v1/trips")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + shipperToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(tripPayload))
                .andExpect(status().isForbidden());

        // 7. Owner 1 publishes trip -> generated available columns populated by MySQL
        MvcResult tripRes = mockMvc.perform(post("/api/v1/trips")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + owner1Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(tripPayload))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("SCHEDULED"))
                .andExpect(jsonPath("$.reservedWeightKg").value(0.0))
                .andExpect(jsonPath("$.availableWeightKg").value(1500.0))
                .andExpect(jsonPath("$.availableVolumeM3").value(10.0))
                .andExpect(jsonPath("$.version").value(0))
                .andReturn();
        JsonNode tripJson = objectMapper.readTree(tripRes.getResponse().getContentAsString());
        long tripId = tripJson.get("id").asLong();
        tripIds.add(tripId);
        assertThat(tripJson.toString()).doesNotContain("email").doesNotContain("phone");

        // 8. Shipper searches available trips via DB query filters
        LocalDate depDate = departure.atZone(ZoneOffset.UTC).toLocalDate();
        mockMvc.perform(get("/api/v1/trips/available")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + shipperToken)
                        .param("origin", "luck")
                        .param("destination", "del")
                        .param("departureDate", depDate.toString())
                        .param("vehicleCategory", "LCV")
                        .param("minAvailableWeight", "1000")
                        .param("minAvailableVolume", "5"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[?(@.id == " + tripId + ")]").exists());

        // 9. Owner 1 updates trip with valid version -> succeeds & increments version; stale version -> 409
        String updateOk = """
                {
                  "maxDeviationKm": 75.00,
                  "maxWeightKg": 1600.00,
                  "maxVolumeM3": 10.000,
                  "departureTime": "%s",
                  "estimatedArrivalTime": "%s",
                  "notes": "Updated note",
                  "version": 0
                }
                """.formatted(departure.plus(1, ChronoUnit.HOURS), arrival.plus(1, ChronoUnit.HOURS));
        mockMvc.perform(put("/api/v1/trips/" + tripId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + owner1Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(updateOk))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.availableWeightKg").value(1600.0))
                .andExpect(jsonPath("$.version").value(1));

        mockMvc.perform(put("/api/v1/trips/" + tripId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + owner1Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(updateOk))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CONCURRENT_MODIFICATION"));

        // 10. Owner 2 cannot view Owner 1's truck or cancel Owner 1's trip
        mockMvc.perform(get("/api/v1/trucks/" + truckId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + owner2Token))
                .andExpect(status().isForbidden());
        mockMvc.perform(patch("/api/v1/trips/" + tripId + "/cancel")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + owner2Token))
                .andExpect(status().isForbidden());

        // 11. Cannot mark truck INACTIVE while active trip exists
        mockMvc.perform(patch("/api/v1/trucks/" + truckId + "/availability")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + owner1Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"availabilityStatus\":\"INACTIVE\"}"))
                .andExpect(status().isConflict());

        // 12. Cancel trip preserves row -> now truck can be marked INACTIVE
        mockMvc.perform(patch("/api/v1/trips/" + tripId + "/cancel")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + owner1Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"));

        mockMvc.perform(patch("/api/v1/trucks/" + truckId + "/availability")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + owner1Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"availabilityStatus\":\"INACTIVE\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.availabilityStatus").value("INACTIVE"));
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

