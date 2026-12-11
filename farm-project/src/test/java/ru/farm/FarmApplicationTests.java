package ru.farm;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.CommandLineRunner;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.http.MediaType;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.security.crypto.password.PasswordEncoder;
import ru.farm.security.JwtService;
import ru.farm.user.User;
import ru.farm.user.UserRepository;

import java.util.UUID;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class FarmApplicationTests {
    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbcTemplate;
    @Autowired UserRepository users;
    @Autowired UserDetailsService userDetailsService;
    @Autowired JwtService jwtService;
    @Autowired PasswordEncoder passwordEncoder;
    @Autowired CommandLineRunner seedFarmData;

    private String login(String username) throws Exception {
        String response = mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"" + username + "\",\"password\":\"farm1234\"}"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return response.split("\"token\":\"")[1].split("\"")[0];
    }

    @Test
    void rejectsInvalidCredentials() throws Exception {
        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"worker\",\"password\":\"wrong\"}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @ExtendWith(OutputCaptureExtension.class)
    void rejectedLoginIsLoggedWithoutCredentials(CapturedOutput output) throws Exception {
        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"username":"log-private-user","password":"log-private-password"}
                                """))
                .andExpect(status().isUnauthorized());

        assertTrue(output.getAll().contains("Request rejected with HTTP status 401"));
        assertFalse(output.getAll().contains("log-private-user"));
        assertFalse(output.getAll().contains("log-private-password"));
    }

    @Test
    void protectedApiReturnsStructuredUnauthorizedResponse() throws Exception {
        mvc.perform(get("/api/fields"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.message").exists());
    }

    @Test
    void swaggerIsPublicAndDocumentsJwtForProtectedEndpoints() throws Exception {
        mvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.info.title").value("Фермерское хозяйство — REST API"))
                .andExpect(jsonPath("$.components.securitySchemes.bearerAuth.type").value("http"))
                .andExpect(jsonPath("$.components.securitySchemes.bearerAuth.scheme").value("bearer"))
                .andExpect(jsonPath("$.paths['/api/fields'].get.security[0].bearerAuth").exists())
                .andExpect(jsonPath("$.paths['/api/auth/password'].put.security[0].bearerAuth").exists())
                .andExpect(jsonPath("$.paths['/api/auth/login'].post.security").doesNotExist());
        mvc.perform(get("/swagger-ui.html")).andExpect(status().is3xxRedirection());
        mvc.perform(get("/swagger-ui/index.html")).andExpect(status().isOk());
        mvc.perform(get("/api/fields")).andExpect(status().isUnauthorized());
    }

    @Test
    void testProfileDoesNotRunFlywayMigrations() {
        Integer historyTables = jdbcTemplate.queryForObject("""
                SELECT COUNT(*) FROM INFORMATION_SCHEMA.TABLES
                WHERE TABLE_SCHEMA = 'PUBLIC' AND UPPER(TABLE_NAME) = 'FLYWAY_SCHEMA_HISTORY'
                """, Integer.class);
        assertEquals(0, historyTables);
    }

    @Test
    void publicPageShellsKeepSensitiveDataBehindRoleProtectedApis() throws Exception {
        for (String page : new String[]{"/dashboard", "/dashboard.html", "/fields", "/users", "/users.html",
                "/account"}) {
            mvc.perform(get(page)).andExpect(status().isOk());
        }
        mvc.perform(get("/api/users").header("Authorization", "Bearer " + login("worker")))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/users").header("Authorization", "Bearer " + login("manager")))
                .andExpect(status().isOk());
    }

    @Test
    void authenticatedUserCanChangeOwnPasswordAndKeepCurrentJwt() throws Exception {
        String token = login("manager");
        User manager = users.findByUsername("manager").orElseThrow();
        String originalHash = manager.getPassword();
        try {
            mvc.perform(put("/api/auth/password").header("Authorization", "Bearer " + token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {"currentPassword":"farm1234","newPassword":"NewPassword123",
                                     "confirmPassword":"NewPassword123"}
                                    """))
                    .andExpect(status().isNoContent()).andExpect(content().string(""));

            String changedHash = users.findByUsername("manager").orElseThrow().getPassword();
            assertNotEquals(originalHash, changedHash);
            assertTrue(passwordEncoder.matches("NewPassword123", changedHash));
            mvc.perform(get("/api/fields").header("Authorization", "Bearer " + token))
                    .andExpect(status().isOk());
            mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {"username":"manager","password":"farm1234"}
                                    """))
                    .andExpect(status().isUnauthorized());
            mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {"username":"manager","password":"NewPassword123"}
                                    """))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.user.password").doesNotExist())
                    .andExpect(content().string(not(containsString("NewPassword123"))));
        } finally {
            manager.setPassword(originalHash);
            users.save(manager);
        }
    }

    @Test
    void passwordChangeRejectsWrongCurrentWeakMismatchAndOverlongUtf8Passwords() throws Exception {
        String token = login("manager");
        String overlongPassword = "я".repeat(37);
        for (String request : new String[]{
                """
                {"currentPassword":"wrong","newPassword":"StrongPass123",
                 "confirmPassword":"StrongPass123"}
                """,
                """
                {"currentPassword":"farm1234","newPassword":"short7",
                 "confirmPassword":"short7"}
                """,
                """
                {"currentPassword":"farm1234","newPassword":"StrongPass123",
                 "confirmPassword":"DifferentPass123"}
                """,
                """
                {"currentPassword":"farm1234","newPassword":"%s",
                 "confirmPassword":"%s"}
                """.formatted(overlongPassword, overlongPassword)
        }) {
            mvc.perform(put("/api/auth/password").header("Authorization", "Bearer " + token)
                            .contentType(MediaType.APPLICATION_JSON).content(request))
                    .andExpect(status().isUnprocessableEntity())
                    .andExpect(jsonPath("$.message").exists())
                    .andExpect(content().string(not(containsString("farm1234"))));
        }
        assertTrue(passwordEncoder.matches("farm1234",
                users.findByUsername("manager").orElseThrow().getPassword()));
    }

    @Test
    void passwordChangeRequiresAuthentication() throws Exception {
        String hashBefore = users.findByUsername("manager").orElseThrow().getPassword();
        mvc.perform(put("/api/auth/password").contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"currentPassword":"farm1234","newPassword":"NewPassword123",
                                 "confirmPassword":"NewPassword123"}
                                """))
                .andExpect(status().isUnauthorized());
        assertEquals(hashBefore, users.findByUsername("manager").orElseThrow().getPassword());
    }

    @Test
    void workerCanReadOnlyAssignedFieldsAndCannotCreateFields() throws Exception {
        String token = login("worker");
        mvc.perform(get("/api/fields/mine").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(2));
        mvc.perform(get("/api/fields/3").header("Authorization", "Bearer " + token))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.status").value(403));
        mvc.perform(post("/api/fields").header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Unauthorized","location":"North","areaHectares":10,
                                 "crop":"WHEAT","status":"ACTIVE"}
                                """))
                .andExpect(status().isForbidden());
    }

    @Test
    void rejectsInvalidFieldInputWithValidationDetails() throws Exception {
        mvc.perform(post("/api/fields").header("Authorization", "Bearer " + login("manager"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":" ","location":"","areaHectares":0,
                                 "crop":"WHEAT","status":"ACTIVE"}
                                """))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.status").value(422))
                .andExpect(jsonPath("$.errors.name").exists())
                .andExpect(jsonPath("$.errors.areaHectares").exists());
    }

    @Test
    void managerCanCreateSearchFilterAndPaginateFields() throws Exception {
        String token = login("manager");
        String created = mvc.perform(post("/api/fields").header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Spring test field","location":"East","areaHectares":12.5,
                                 "crop":"BARLEY","status":"HARVESTED","yieldCentnersPerHectare":35.5,
                                 "notes":"must not be mass-assigned"}
                                """))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.name").value("Spring test field"))
                .andExpect(content().string(not(containsString("must not be mass-assigned"))))
                .andReturn().getResponse().getContentAsString();
        String code = created.split("\"code\":\"")[1].split("\"")[0];
        mvc.perform(get("/api/fields").param("q", "Spring test field").param("crop", "BARLEY")
                        .param("status", "HARVESTED").param("page", "0").param("size", "1")
                        .param("sort", "areaHectares").param("direction", "desc")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].crop").value("BARLEY"));
        mvc.perform(get("/api/fields").param("q", code)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].code").value(code));
        mvc.perform(get("/api/fields").param("q", "' OR 1=1 --")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(0));
        mvc.perform(get("/api/fields/stats").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk()).andExpect(jsonPath("$.byStatus.ACTIVE").exists())
                .andExpect(jsonPath("$.byCrop.WHEAT").exists())
                .andExpect(jsonPath("$.userCount").value(org.hamcrest.Matchers.greaterThanOrEqualTo(3)))
                .andExpect(jsonPath("$.averageYield").value(33.45));
    }

    @Test
    void softDeleteHidesFieldFromReads() throws Exception {
        String token = login("manager");
        String body = mvc.perform(post("/api/fields").header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Temporary field","location":"East","areaHectares":2,
                                 "crop":"SOY","status":"ACTIVE"}
                                """))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        long id = Long.parseLong(body.split("\"id\":")[1].split(",")[0]);
        mvc.perform(delete("/api/fields/" + id).header("Authorization", "Bearer " + token))
                .andExpect(status().isNoContent());
        mvc.perform(get("/api/fields/" + id).header("Authorization", "Bearer " + token))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.status").value(404));
        mvc.perform(get("/api/fields").param("q", "Temporary field")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(0));
    }

    @Test
    void managerCannotCreateUsersAndAdminRejectsDuplicates() throws Exception {
        String manager = login("manager");
        mvc.perform(get("/api/users").header("Authorization", "Bearer " + manager))
                .andExpect(status().isOk());
        mvc.perform(post("/api/users").header("Authorization", "Bearer " + manager)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"username":"newworker","fullName":"New Worker","email":"new@farm.local",
                                 "password":"password123","role":"WORKER"}
                                """))
                .andExpect(status().isForbidden());
        String admin = login("admin");
        String request = """
                {"username":"newworker","fullName":"New Worker","email":"new@farm.local",
                 "password":"password123","role":"WORKER"}
                """;
        mvc.perform(post("/api/users").header("Authorization", "Bearer " + admin)
                        .contentType(MediaType.APPLICATION_JSON).content(request))
                .andExpect(status().isCreated());
        mvc.perform(post("/api/users").header("Authorization", "Bearer " + admin)
                        .contentType(MediaType.APPLICATION_JSON).content(request))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.status").value(409));
        mvc.perform(post("/api/users").header("Authorization", "Bearer " + admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"username":" newworker ","fullName":"Duplicate Username",
                                 "email":"different@farm.local","password":"password123","role":"WORKER"}
                                """))
                .andExpect(status().isConflict());
        mvc.perform(post("/api/users").header("Authorization", "Bearer " + admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"username":"newworker2","fullName":"Duplicate Email",
                                 "email":"NEW@FARM.LOCAL","password":"password123","role":"WORKER"}
                                """))
                .andExpect(status().isConflict());
        mvc.perform(post("/api/users").header("Authorization", "Bearer " + admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"username":"unicodepassword","fullName":"Unicode Password",
                                 "email":"unicode@farm.local","password":"%s","role":"WORKER"}
                                """.formatted("я".repeat(40))))
                .andExpect(status().isUnprocessableEntity());
    }

    @Test
    void rejectsInvalidPageAndUnknownApiResource() throws Exception {
        String token = login("manager");
        mvc.perform(get("/api/fields").param("page", "-1")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.status").value(422));
        mvc.perform(get("/api/not-a-resource").header("Authorization", "Bearer " + token))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.status").value(404));
    }

    @Test
    void rejectsInvalidEnumsDatesAndHarvestData() throws Exception {
        String token = login("manager");
        mvc.perform(post("/api/fields").header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Bad crop","location":"East","areaHectares":4,
                                 "crop":"INVALID","status":"ACTIVE"}
                                """))
                .andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.status").value(422));
        mvc.perform(post("/api/fields").header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Bad date","location":"East","areaHectares":4,
                                 "crop":"WHEAT","status":"ACTIVE","plantingDate":"not-a-date"}
                                """))
                .andExpect(status().isUnprocessableEntity());
        mvc.perform(post("/api/fields").header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Reversed dates","location":"East","areaHectares":4,
                                 "crop":"WHEAT","status":"ACTIVE","plantingDate":"2026-05-01",
                                 "expectedHarvestDate":"2026-04-01"}
                                """))
                .andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.status").value(422));
        mvc.perform(post("/api/fields").header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Wrong yield","location":"East","areaHectares":4,
                                 "crop":"WHEAT","status":"ACTIVE","yieldCentnersPerHectare":20}
                                """))
                .andExpect(status().isUnprocessableEntity());
    }

    @Test
    void validatesRoleChangesOnServer() throws Exception {
        mvc.perform(patch("/api/users/1/role").header("Authorization", "Bearer " + login("admin"))
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.errors.role").exists());
    }

    @Test
    void preventsDemotingLastActiveAdminButAllowsItWhenAnotherAdminRemains() throws Exception {
        String adminToken = login("admin");
        User admin = users.findByUsername("admin").orElseThrow();
        assertEquals(1, users.findAll().stream()
                .filter(user -> user.isEnabled() && user.getRole() == ru.farm.user.Role.ADMIN).count());

        mvc.perform(patch("/api/users/" + admin.getId() + "/role")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"role\":\"WORKER\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("Нельзя понизить роль последнего активного администратора"));
        assertEquals(ru.farm.user.Role.ADMIN, users.findByUsername("admin").orElseThrow().getRole());

        String suffix = UUID.randomUUID().toString().replace("-", "");
        String backupUsername = "backupadmin" + suffix;
        User backupAdmin = new User();
        backupAdmin.setUsername(backupUsername);
        backupAdmin.setFullName("Backup Administrator");
        backupAdmin.setEmail(backupUsername + "@farm.local");
        backupAdmin.setPassword(passwordEncoder.encode("password123"));
        backupAdmin.setRole(ru.farm.user.Role.ADMIN);
        backupAdmin = users.save(backupAdmin);
        Long backupAdminId = backupAdmin.getId();

        try {
            mvc.perform(patch("/api/users/" + admin.getId() + "/role")
                            .header("Authorization", "Bearer " + adminToken)
                            .contentType(MediaType.APPLICATION_JSON).content("{\"role\":\"WORKER\"}"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.role").value("WORKER"));
            assertEquals(ru.farm.user.Role.ADMIN,
                    users.findByUsername(backupUsername).orElseThrow().getRole());
        } finally {
            users.findByUsername("admin").ifPresent(user -> {
                user.setRole(ru.farm.user.Role.ADMIN);
                users.save(user);
            });
            users.deleteById(backupAdminId);
        }
    }

    @Test
    void managerCanReadUpdateAndFilterAssignedFields() throws Exception {
        String manager = login("manager");
        mvc.perform(get("/api/fields/1").header("Authorization", "Bearer " + manager))
                .andExpect(status().isOk()).andExpect(jsonPath("$.id").value(1));
        mvc.perform(put("/api/fields/1").header("Authorization", "Bearer " + manager)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Updated northern field","location":"North",
                                 "areaHectares":42.50,"crop":"WHEAT","status":"ACTIVE","workerId":3}
                                """))
                .andExpect(status().isOk()).andExpect(jsonPath("$.code").value("F-000001"))
                .andExpect(jsonPath("$.workerId").value(3));
        mvc.perform(get("/api/fields").param("workerId", "3").param("q", "Updated northern field")
                        .param("sort", "unsupported")
                        .header("Authorization", "Bearer " + manager))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].name").value("Updated northern field"));
    }

    @Test
    void rejectsAssignmentsToMissingUsersAndNonWorkers() throws Exception {
        String manager = login("manager");
        for (long workerId : new long[]{9999, 2}) {
            mvc.perform(post("/api/fields").header("Authorization", "Bearer " + manager)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {"name":"Invalid assignment","location":"East","areaHectares":3,
                                     "crop":"WHEAT","status":"ACTIVE","workerId":%d}
                                    """.formatted(workerId)))
                    .andExpect(status().isBadRequest()).andExpect(jsonPath("$.status").value(400));
        }
    }

    @Test
    void workerStatsOnlyIncludeAssignedFieldsAndHandleMissingYield() throws Exception {
        String worker = login("worker");
        mvc.perform(get("/api/fields").header("Authorization", "Bearer " + worker))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(2));
        mvc.perform(get("/api/fields/stats").header("Authorization", "Bearer " + worker))
                .andExpect(status().isOk()).andExpect(jsonPath("$.fieldCount").value(2))
                .andExpect(jsonPath("$.totalArea").value(70.50))
                .andExpect(jsonPath("$.averageYield").doesNotExist())
                .andExpect(jsonPath("$.activeCount").value(1));
    }

    @Test
    void authenticatedUsersCanOpenApplicationPages() throws Exception {
        String manager = login("manager");
        for (String page : new String[]{"/login", "/dashboard", "/fields", "/fields/1", "/account",
                "/my-fields", "/users", "/about"}) {
            mvc.perform(get(page).header("Authorization", "Bearer " + manager))
                    .andExpect(status().isOk());
        }
    }

    @Test
    void malformedTokensAndRequestsReturnClientErrors() throws Exception {
        mvc.perform(get("/api/fields").header("Authorization", "Bearer malformed-token"))
                .andExpect(status().isUnauthorized());
        String manager = login("manager");
        mvc.perform(get("/api/fields").param("status", "UNKNOWN")
                        .header("Authorization", "Bearer " + manager))
                .andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.status").value(422));
        mvc.perform(post("/api/fields").header("Authorization", "Bearer " + manager)
                        .contentType(MediaType.APPLICATION_JSON).content("{"))
                .andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.status").value(422));
    }

    @Test
    void adminCanChangeRolesAndMissingUsersReturnNotFound() throws Exception {
        String admin = login("admin");
        String suffix = UUID.randomUUID().toString().replace("-", "");
        String body = mvc.perform(post("/api/users").header("Authorization", "Bearer " + admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"username":"coverage%s","fullName":"Coverage User",
                                 "email":"coverage-%s@farm.local","password":"password123","role":"WORKER"}
                                """.formatted(suffix, suffix)))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        long id = Long.parseLong(body.split("\"id\":")[1].split(",")[0]);
        mvc.perform(patch("/api/users/" + id + "/role").header("Authorization", "Bearer " + admin)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"role\":\"MANAGER\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.role").value("MANAGER"));
        mvc.perform(patch("/api/users/999999/role").header("Authorization", "Bearer " + admin)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"role\":\"WORKER\"}"))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.status").value(404));
    }

    @Test
    void disabledUsersCannotAuthenticateAndUnknownUsersAreRejected() throws Exception {
        assertThrows(UsernameNotFoundException.class,
                () -> userDetailsService.loadUserByUsername("unknown-coverage-user"));
        User disabled = new User();
        disabled.setUsername("disabled-" + UUID.randomUUID());
        disabled.setFullName("Disabled User");
        disabled.setEmail(disabled.getUsername() + "@farm.local");
        disabled.setPassword("unused");
        disabled.setRole(ru.farm.user.Role.WORKER);
        disabled.setEnabled(false);
        users.save(disabled);
        String token = jwtService.issue(disabled.getUsername(), disabled.getRole().name());
        mvc.perform(get("/api/fields").header("Authorization", "Bearer " + token))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void jwtForDeletedUserIsRejectedAsUnauthorized() throws Exception {
        String token = jwtService.issue("deleted-" + UUID.randomUUID(), "WORKER");
        mvc.perform(get("/api/fields").header("Authorization", "Bearer " + token))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void testDataSeedingIsIdempotent() throws Exception {
        long userCount = users.count();
        assertDoesNotThrow(() -> seedFarmData.run());
        assertEquals(userCount, users.count());
    }

    @Test
    void jwtServiceRejectsShortSigningSecrets() {
        assertThrows(IllegalStateException.class, () -> new JwtService("short-secret", 60_000));
    }
}
