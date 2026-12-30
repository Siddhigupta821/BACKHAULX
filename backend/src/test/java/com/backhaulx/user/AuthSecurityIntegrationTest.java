package com.backhaulx.user;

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
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

/**
 * End-to-end authentication, JWT, RBAC, profile management, and admin user-management
 * tests against {@code backhaulx_test} (never the development {@code backhaulx} DB).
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
class AuthSecurityIntegrationTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private UserRepository userRepository;
    @Autowired private PasswordEncoder passwordEncoder;

    private final List<Long> createdUserIds = new ArrayList<>();

    @AfterEach
    void cleanup() {
        for (Long id : createdUserIds) {
            userRepository.deleteById(id);
        }
        createdUserIds.clear();
    }

    @Test
    void fullAuthRbacProfileAndAdminSuspensionFlow() throws Exception {
        String tag = UUID.randomUUID().toString().replace("-", "").substring(0, 8);
        String shipperEmail = "shipper-" + tag + "@example.com";
        String ownerEmail = "owner-" + tag + "@example.com";
        String adminEmail = "admin-" + tag + "@example.com";
        String shipperPhone = "91" + digits(8);
        String ownerPhone = "92" + digits(8);
        String adminPhone = "93" + digits(8);

        // 1. Public health endpoint works WITHOUT JWT
        mockMvc.perform(get("/api/v1/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"));

        // 2. Protected endpoints reject missing & malformed tokens with JSON 401
        mockMvc.perform(get("/api/v1/users/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));

        mockMvc.perform(get("/api/v1/users/me").header(HttpHeaders.AUTHORIZATION, "Bearer invalid.jwt.token"))
                .andExpect(status().isUnauthorized());

        // 3. Public ADMIN registration is BLOCKED
        mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "fullName": "Hacker",
                                  "email": "evil-%s@example.com",
                                  "phone": "94%s",
                                  "password": "Password@123",
                                  "role": "ADMIN"
                                }
                                """.formatted(tag, digits(8))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ADMIN_REGISTRATION_FORBIDDEN"));

        // 4. Register SHIPPER (success, no passwordHash exposed)
        MvcResult shipperReg = mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "fullName": "Farmer Test",
                                  "email": "%s",
                                  "phone": "%s",
                                  "password": "Password@123",
                                  "role": "SHIPPER",
                                  "shipperType": "FARMER",
                                  "city": "Lucknow",
                                  "address": "Mandi Road"
                                }
                                """.formatted(shipperEmail, shipperPhone)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.role").value("SHIPPER"))
                .andExpect(jsonPath("$.passwordHash").doesNotExist())
                .andReturn();
        long shipperId = objectMapper.readTree(shipperReg.getResponse().getContentAsString()).get("id").asLong();
        createdUserIds.add(shipperId);

        // 5. Register TRUCK_OWNER
        MvcResult ownerReg = mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "fullName": "Fleet Owner",
                                  "email": "%s",
                                  "phone": "%s",
                                  "password": "Password@123",
                                  "role": "TRUCK_OWNER",
                                  "businessName": "Swift Logistics",
                                  "city": "Delhi"
                                }
                                """.formatted(ownerEmail, ownerPhone)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.role").value("TRUCK_OWNER"))
                .andReturn();
        createdUserIds.add(objectMapper.readTree(ownerReg.getResponse().getContentAsString()).get("id").asLong());

        // 6. Seed ADMIN directly via controlled repository path
        User admin = userRepository.save(new User(
                "Platform Admin", adminEmail, adminPhone,
                passwordEncoder.encode("AdminPass@123"), UserRole.ADMIN
        ));
        createdUserIds.add(admin.getId());

        // 7. Duplicate email rejected with 409
        mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "fullName": "Dup",
                                  "email": "%s",
                                  "phone": "95%s",
                                  "password": "Password@123",
                                  "role": "SHIPPER",
                                  "shipperType": "FARMER"
                                }
                                """.formatted(shipperEmail, digits(8))))
                .andExpect(status().isConflict());

        // 8. Weak password rejected with 400
        mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "fullName": "Weak",
                                  "email": "weak-%s@example.com",
                                  "phone": "96%s",
                                  "password": "weak",
                                  "role": "SHIPPER",
                                  "shipperType": "FARMER"
                                }
                                """.formatted(tag, digits(8))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));

        // 9. Login tokens
        String shipperToken = loginAndGetToken(shipperEmail, "Password@123");
        String ownerToken = loginAndGetToken(ownerEmail, "Password@123");
        String adminToken = loginAndGetToken(adminEmail, "AdminPass@123");

        // 10. Profile read + safe update (ignores injected role/status!)
        mockMvc.perform(get("/api/v1/users/me").header(HttpHeaders.AUTHORIZATION, "Bearer " + shipperToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value(shipperEmail))
                .andExpect(jsonPath("$.passwordHash").doesNotExist());

        mockMvc.perform(put("/api/v1/users/me")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + shipperToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "fullName": "Farmer Updated",
                                  "phone": "%s",
                                  "businessName": "Green Fields",
                                  "city": "Kanpur",
                                  "address": "New Mandi",
                                  "role": "ADMIN",
                                  "status": "SUSPENDED"
                                }
                                """.formatted(shipperPhone)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fullName").value("Farmer Updated"))
                .andExpect(jsonPath("$.role").value("SHIPPER"))
                .andExpect(jsonPath("$.status").value("ACTIVE"));

        // 11. Change password -> old password fails, new password works
        mockMvc.perform(put("/api/v1/users/me/password")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + shipperToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "currentPassword": "Password@123",
                                  "newPassword": "NewPassword@456"
                                }
                                """))
                .andExpect(status().isNoContent());

        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"%s","password":"Password@123"}
                                """.formatted(shipperEmail)))
                .andExpect(status().isUnauthorized());

        String shipperNewToken = loginAndGetToken(shipperEmail, "NewPassword@456");

        // 12. RBAC: SHIPPER and TRUCK_OWNER cannot hit admin APIs
        mockMvc.perform(get("/api/v1/admin/users").header(HttpHeaders.AUTHORIZATION, "Bearer " + shipperNewToken))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/admin/users").header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken))
                .andExpect(status().isForbidden());

        // 13. ADMIN lists users cleanly with pagination & safe sort
        MvcResult listRes = mockMvc.perform(get("/api/v1/admin/users?page=0&size=10&sortBy=passwordHash&sortDir=asc")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content").isArray())
                .andReturn();
        assertThat(listRes.getResponse().getContentAsString()).doesNotContain("passwordHash");

        // 14. ADMIN cannot suspend self
        mockMvc.perform(patch("/api/v1/admin/users/" + admin.getId() + "/suspend")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isUnprocessableEntity());

        // 15. ADMIN suspends shipper -> unexpired token immediately rejected, login rejected
        mockMvc.perform(patch("/api/v1/admin/users/" + shipperId + "/suspend")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SUSPENDED"));

        mockMvc.perform(get("/api/v1/users/me").header(HttpHeaders.AUTHORIZATION, "Bearer " + shipperNewToken))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"%s","password":"NewPassword@456"}
                                """.formatted(shipperEmail)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ACCOUNT_SUSPENDED"));

        // 16. ADMIN reactivates shipper -> login & profile work again
        mockMvc.perform(patch("/api/v1/admin/users/" + shipperId + "/reactivate")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACTIVE"));

        String reactivatedToken = loginAndGetToken(shipperEmail, "NewPassword@456");
        mockMvc.perform(get("/api/v1/users/me").header(HttpHeaders.AUTHORIZATION, "Bearer " + reactivatedToken))
                .andExpect(status().isOk());
    }

    private String loginAndGetToken(String email, String password) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"%s","password":"%s"}
                                """.formatted(email, password)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tokenType").value("Bearer"))
                .andExpect(jsonPath("$.accessToken").isNotEmpty())
                .andReturn();
        JsonNode json = objectMapper.readTree(result.getResponse().getContentAsString());
        assertThat(json.toString()).doesNotContain("passwordHash");
        return json.get("accessToken").asText();
    }

    private static String digits(int count) {
        String d = String.valueOf(Math.abs(UUID.randomUUID().getMostSignificantBits()));
        while (d.length() < count) {
            d = d + "7";
        }
        return d.substring(0, count);
    }
}

