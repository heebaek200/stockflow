package com.stockflow.stockflow.account;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.stockflow.stockflow._core.config.AuthSettings;
import com.stockflow.stockflow.account.entity.Owner;
import com.stockflow.stockflow.account.entity.Staff;
import com.stockflow.stockflow.account.enums.SignupMethod;
import com.stockflow.stockflow.account.repository.OwnerRepository;
import com.stockflow.stockflow.account.repository.StaffRepository;
import com.stockflow.stockflow.account.security.AccessTokens;
import com.stockflow.stockflow.account.security.AccountRole;
import com.stockflow.stockflow.account.security.LoginSessions;
import com.stockflow.stockflow.account.security.RefreshCookies;
import com.stockflow.stockflow.account.service.EmailVerification;
import com.stockflow.stockflow.account.service.TestMailbox;
import jakarta.servlet.http.Cookie;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import tools.jackson.databind.ObjectMapper;

/** 전용 MySQL과 Redis에서 점주 본인 계정 변경과 로그아웃을 검증한다. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("ci")
@EnabledIfEnvironmentVariable(named = "RUN_FOUNDATION_INTEGRATION", matches = "true")
class OwnerAccountIntegrationTest {
    private static final String DISPLAY_NAME = "/api/auth/owners/me/display-name";
    private static final String PASSWORD = "/api/auth/owners/me/password";
    private static final String ME = "/api/auth/me";

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired OwnerRepository owners;
    @Autowired StaffRepository staff;
    @Autowired PasswordEncoder passwords;
    @Autowired LoginSessions sessions;
    @Autowired AccessTokens tokens;
    @Autowired AuthSettings settings;
    @Autowired JdbcTemplate jdbc;
    @Autowired StringRedisTemplate redis;
    @Autowired EmailVerification verification;
    @Autowired TestMailbox mailbox;

    @Test
    void savesDisplayNameForEmailAndSocialOwnersAndKeepsItAfterRejectedSave() throws Exception {
        String email = email();
        String password = UUID.randomUUID().toString();
        Owner direct = directOwner(email, password);
        Owner social = owners.saveAndFlush(Owner.socialSignup(email, "소셜 점주", SignupMethod.GOOGLE));
        String directAccess = loginAccess(email, password);
        String socialAccess = bearer(sessions.start(social.getId(), AccountRole.OWNER));

        change(DISPLAY_NAME, directAccess, Map.of("displayName", "  새 닉네임  "))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.displayName").value("새 닉네임"));
        change(DISPLAY_NAME, directAccess, Map.of("displayName", "가".repeat(101)))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.errors[0].field").value("displayName"));
        mvc.perform(get(ME).header(HttpHeaders.AUTHORIZATION, loginAccess(email, password)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.displayName").value("새 닉네임"));
        mvc.perform(get(ME).header(HttpHeaders.AUTHORIZATION, socialAccess))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.displayName").value("소셜 점주"));

        change(DISPLAY_NAME, socialAccess, Map.of("displayName", "새 소셜 닉네임")).andExpect(status().isOk());
        mvc.perform(get(ME).header(HttpHeaders.AUTHORIZATION, socialAccess))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.displayName").value("새 소셜 닉네임"));
        assertThat(owners.findById(direct.getId()).orElseThrow().getDisplayName()).isEqualTo("새 닉네임");
    }

    @Test
    void changesEmailOwnerPasswordAndReplacesOnlyTheRequestingBrowsersSession() throws Exception {
        String email = email();
        String oldPassword = UUID.randomUUID().toString();
        String newPassword = UUID.randomUUID().toString();
        directOwner(email, oldPassword);
        var original = login(email, oldPassword).andExpect(status().isOk()).andReturn().getResponse();
        var otherDevice = login(email, oldPassword).andExpect(status().isOk()).andReturn().getResponse();
        String access = readAccess(original);
        String otherEmail = email();
        directOwner(otherEmail, oldPassword);
        var unrelated = login(otherEmail, oldPassword).andExpect(status().isOk()).andReturn().getResponse();
        mvc.perform(get(ME).header(HttpHeaders.AUTHORIZATION, access))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.ownerContext.canChangePassword").value(true));

        change(PASSWORD, access, Map.of("currentPassword", UUID.randomUUID().toString(), "newPassword", newPassword))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("CURRENT_PASSWORD_INVALID"));
        change(PASSWORD, access, Map.of("currentPassword", oldPassword, "newPassword", "가".repeat(25)))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.errors[0].field").value("newPassword"));
        change(PASSWORD, access, Map.of("currentPassword", oldPassword, "newPassword", oldPassword))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.errors[0].code").value("INVALID_VALUE"));
        mvc.perform(get(ME).header(HttpHeaders.AUTHORIZATION, readAccess(otherDevice))).andExpect(status().isOk());

        var changed = change(PASSWORD, access, Map.of("currentPassword", oldPassword, "newPassword", newPassword))
                .andExpect(status().isNoContent()).andReturn().getResponse();
        assertThat(changed.getContentAsString()).isEmpty();
        assertThat(changed.getHeader(HttpHeaders.SET_COOKIE)).contains("HttpOnly", "Secure", "SameSite=Strict");
        var replacement = requireCookie(changed);
        assertThat(replacement.getValue()).isNotEqualTo(requireCookie(original).getValue());
        assertThat(replacement.getValue()).isNotEqualTo(requireCookie(otherDevice).getValue());
        for (var prior : new MockHttpServletResponse[]{original, otherDevice}) {
            mvc.perform(get(ME).header(HttpHeaders.AUTHORIZATION, readAccess(prior)))
                    .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
            refresh(requireCookie(prior)).andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
        }
        var renewed = refresh(replacement).andExpect(status().isOk()).andReturn().getResponse();
        mvc.perform(get(ME).header(HttpHeaders.AUTHORIZATION, readAccess(renewed)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.displayName").value("이메일 점주"));
        mvc.perform(get(ME).header(HttpHeaders.AUTHORIZATION, readAccess(unrelated))).andExpect(status().isOk());
        refresh(requireCookie(unrelated)).andExpect(status().isOk());
        login(email, newPassword).andExpect(status().isOk());
        login(email, oldPassword).andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"));
    }

    @Test
    void sharesPasswordAttemptLimitAcrossDevicesAndEndpointsAndResetsAfterSuccessOrExpiry() throws Exception {
        String email = email();
        String password = UUID.randomUUID().toString();
        Owner owner = directOwner(email, password);
        String access = loginAccess(email, password);
        String secondDevice = loginAccess(email, password);
        String wrong = UUID.randomUUID().toString();
        String replacement = UUID.randomUUID().toString();
        var wrongPasswordChange = Map.of("currentPassword", wrong, "newPassword", replacement);
        String attemptKey = "auth:owner:password-attempts:" + owner.getAccountUuid();

        for (int i = 0; i < 4; i++) {
            change(PASSWORD, access, wrongPasswordChange).andExpect(status().isBadRequest());
        }
        // 비밀번호가 맞으면 후속 입력 검증이 실패해도 비밀번호 실패 기록은 사라진다.
        change(PASSWORD, secondDevice, Map.of("currentPassword", password, "newPassword", password))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.errors[0].code").value("INVALID_VALUE"));
        assertThat(redis.hasKey(attemptKey)).isFalse();

        for (int i = 0; i < 4; i++) {
            change(PASSWORD, access, wrongPasswordChange).andExpect(status().isBadRequest());
        }
        withdraw(secondDevice, wrong, false).andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value("OWNER_PASSWORD_ATTEMPTS_EXCEEDED"));
        assertThat(redis.getExpire(attemptKey, TimeUnit.SECONDS)).isBetween(1L, 900L);

        change(PASSWORD, secondDevice, Map.of("currentPassword", password, "newPassword", replacement))
                .andExpect(status().isTooManyRequests());
        withdraw(access, password, false).andExpect(status().isTooManyRequests());
        login(email, password).andExpect(status().isOk());
        String otherEmail = email();
        directOwner(otherEmail, password);
        withdraw(loginAccess(otherEmail, password), password, false).andExpect(status().isNoContent());

        assertThat(redis.expire(attemptKey, java.time.Duration.ZERO)).isTrue();
        change(PASSWORD, secondDevice, Map.of("currentPassword", password, "newPassword", replacement))
                .andExpect(status().isNoContent());
        login(email, replacement).andExpect(status().isOk());
    }

    @Test
    void deniesSocialPasswordChangesAndStaffUseOfOwnerEndpoints() throws Exception {
        String password = UUID.randomUUID().toString();
        Owner social = owners.saveAndFlush(Owner.socialSignup(email(), "소셜 점주", SignupMethod.NAVER));
        String socialAccess = bearer(sessions.start(social.getId(), AccountRole.OWNER));
        mvc.perform(get(ME).header(HttpHeaders.AUTHORIZATION, socialAccess))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.ownerContext.canChangePassword").value(false));
        var body = Map.of("currentPassword", password, "newPassword", UUID.randomUUID().toString());
        change(PASSWORD, socialAccess, body).andExpect(status().isForbidden());
        assertThat(owners.findById(social.getId()).orElseThrow().getPasswordHash()).isNull();

        Staff member = staff.saveAndFlush(Staff.create(social, UUID.randomUUID().toString(), "점원",
                passwords.encode(password)));
        String staffAccess = bearer(sessions.start(member.getId(), AccountRole.STAFF));
        change(PASSWORD, staffAccess, body).andExpect(status().isForbidden());
        change(DISPLAY_NAME, staffAccess, Map.of("displayName", "변경 시도")).andExpect(status().isForbidden());
        withdraw(socialAccess, password, false).andExpect(status().isForbidden());
        withdraw(staffAccess, password, false).andExpect(status().isForbidden());
    }

    @Test
    void requiresPasswordAndStoreConfirmationThenClosesAllSessionsAndAllowsIndependentSignup() throws Exception {
        String email = email();
        String password = UUID.randomUUID().toString();
        long ownerId = directOwner(email, password).getId();
        var browser = login(email, password).andExpect(status().isOk()).andReturn().getResponse();
        var otherBrowser = login(email, password).andExpect(status().isOk()).andReturn().getResponse();
        String access = readAccess(browser);
        String withdrawnDisplayName = "탈퇴 전 바꾼 닉네임";
        change(DISPLAY_NAME, access, Map.of("displayName", withdrawnDisplayName)).andExpect(status().isOk());
        jdbc.update("""
                INSERT INTO store (owner_id, name, created_at, updated_at)
                VALUES (?, '탈퇴 점포', UTC_TIMESTAMP(6), UTC_TIMESTAMP(6))
                """, ownerId);
        jdbc.update("""
                INSERT INTO owner_post (owner_id, category, title, content, created_at, updated_at)
                VALUES (?, 'FREE', '보존할 업무 이력', '기존 게시글', UTC_TIMESTAMP(6), UTC_TIMESTAMP(6))
                """, ownerId);
        long postId = jdbc.queryForObject("SELECT id FROM owner_post WHERE owner_id = ?", Long.class, ownerId);
        Staff member = staff.saveAndFlush(Staff.create(owners.getReferenceById(ownerId), UUID.randomUUID().toString(),
                "점원", passwords.encode(password)));
        LoginSessions.Login staffSession = sessions.start(member.getId(), AccountRole.STAFF);

        withdraw(access, UUID.randomUUID().toString(), false).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("CURRENT_PASSWORD_INVALID"));
        withdraw(access, password, false).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("OWNER_WITHDRAWAL_STORE_CONFIRMATION"));
        mvc.perform(get(ME).header(HttpHeaders.AUTHORIZATION, access)).andExpect(status().isOk());
        assertThat(owners.findById(ownerId)).isPresent();

        var response = withdraw(access, password, true).andExpect(status().isNoContent()).andReturn().getResponse();
        assertThat(requireCookie(response).getMaxAge()).isZero();
        for (var previous : new MockHttpServletResponse[]{browser, otherBrowser}) {
            mvc.perform(get(ME).header(HttpHeaders.AUTHORIZATION, readAccess(previous))).andExpect(status().isUnauthorized());
            refresh(requireCookie(previous)).andExpect(status().isUnauthorized());
        }
        mvc.perform(get(ME).header(HttpHeaders.AUTHORIZATION, bearer(staffSession))).andExpect(status().isUnauthorized());
        refresh(new Cookie(RefreshCookies.NAME, staffSession.refreshCookie())).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/auth/staff/login").contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(
                Map.of("loginId", member.getLoginId(), "password", password)))).andExpect(status().isUnauthorized());
        login(email, password).andExpect(status().isUnauthorized());
        assertThat(owners.findById(ownerId)).isEmpty();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM owner_identity WHERE id = ?", Integer.class, ownerId))
                .isEqualTo(1);
        var withdrawal = jdbc.queryForMap("SELECT * FROM owner_withdrawal WHERE owner_id = ?", ownerId);
        assertThat(withdrawal).containsOnlyKeys("owner_id", "email", "display_name", "signup_method", "withdrawn_at")
                .containsEntry("email", email)
                .containsEntry("display_name", withdrawnDisplayName)
                .containsEntry("signup_method", "EMAIL")
                .doesNotContainEntry("withdrawn_at", null);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM store WHERE owner_id = ?", Integer.class, ownerId)).isEqualTo(1);

        String proof = verification.confirm(verification.send(email), mailbox.takeCode(email).orElseThrow());
        mvc.perform(post("/api/auth/owners/signup").contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(
                Map.of("email", email, "password", password, "displayName", "새 점주", "verificationToken", proof))))
                .andExpect(status().isCreated());
        long newOwnerId = jdbc.queryForObject("SELECT id FROM owner WHERE email = ?", Long.class, email);
        assertThat(newOwnerId).isNotEqualTo(ownerId);
        assertThat(jdbc.queryForMap("SELECT * FROM owner_withdrawal WHERE owner_id = ?", ownerId)).isEqualTo(withdrawal);
        String newAccess = loginAccess(email, password);
        mvc.perform(get(ME).header(HttpHeaders.AUTHORIZATION, newAccess)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.accountId").value(Math.toIntExact(newOwnerId)))
                .andExpect(jsonPath("$.data.displayName").value("새 점주"))
                .andExpect(jsonPath("$.data.ownerContext.activeStoreIds").isEmpty());
        mvc.perform(get("/api/owner-posts/{id}", postId).header(HttpHeaders.AUTHORIZATION, newAccess))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.title").value("보존할 업무 이력"))
                .andExpect(jsonPath("$.data.authorName").value("탈퇴한 점주"))
                .andExpect(jsonPath("$.data.mine").value(false));
        for (var previous : new MockHttpServletResponse[]{browser, otherBrowser}) {
            mvc.perform(get(ME).header(HttpHeaders.AUTHORIZATION, readAccess(previous))).andExpect(status().isUnauthorized());
            refresh(requireCookie(previous)).andExpect(status().isUnauthorized());
        }
    }

    @Test
    void blocksWithdrawalWithUnexpiredEntitlementEvenBeforeItsStartAndAllowsAfterExpiry() throws Exception {
        String email = email();
        String password = UUID.randomUUID().toString();
        long ownerId = directOwner(email, password).getId();
        String order = UUID.randomUUID().toString();
        jdbc.update("""
                INSERT INTO payment (owner_id, provider_code, request_key, merchant_order_id, provider_payment_id,
                    amount, status, requested_at, approved_at)
                VALUES (?, 'KAKAOPAY', ?, ?, ?, 9900, 'APPROVED', UTC_TIMESTAMP(6), UTC_TIMESTAMP(6))
                """, ownerId, order, order, order);
        jdbc.update("""
                INSERT INTO entitlement (owner_id, payment_id, acquired_at, starts_at, expires_at)
                SELECT owner_id, id, approved_at, approved_at + INTERVAL 1 DAY, approved_at + INTERVAL 31 DAY
                FROM payment WHERE merchant_order_id = ?
                """, order);
        String access = loginAccess(email, password);
        withdraw(access, password, true).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("OWNER_WITHDRAWAL_ENTITLEMENT"));
        jdbc.update("""
                UPDATE entitlement SET acquired_at = UTC_TIMESTAMP(6) - INTERVAL 32 DAY,
                    starts_at = UTC_TIMESTAMP(6) - INTERVAL 31 DAY, expires_at = UTC_TIMESTAMP(6) - INTERVAL 1 DAY
                WHERE owner_id = ?
                """, ownerId);
        withdraw(access, password, false).andExpect(status().isNoContent());
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM entitlement WHERE owner_id = ?", Integer.class, ownerId))
                .isEqualTo(1);
    }

    @Test
    void logoutRevokesBothAccessTokenAndRefreshCookie() throws Exception {
        String email = email();
        String password = UUID.randomUUID().toString();
        directOwner(email, password);
        var signedIn = login(email, password).andExpect(status().isOk()).andReturn().getResponse();
        String access = "Bearer " + json.readTree(signedIn.getContentAsString()).at("/data/accessToken").asString();
        var refresh = signedIn.getCookie(RefreshCookies.NAME);
        assertThat(refresh).isNotNull();

        mvc.perform(post("/api/auth/logout").header(HttpHeaders.ORIGIN, settings.origin())
                        .header(HttpHeaders.AUTHORIZATION, access).cookie(refresh))
                .andExpect(status().isNoContent());
        mvc.perform(get(ME).header(HttpHeaders.AUTHORIZATION, access)).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/auth/refresh").header(HttpHeaders.ORIGIN, settings.origin()).cookie(refresh))
                .andExpect(status().isUnauthorized());
    }

    private static String email() {
        return UUID.randomUUID() + "@example.test";
    }

    private Owner directOwner(String email, String password) {
        return owners.saveAndFlush(Owner.directSignup(email, "이메일 점주", passwords.encode(password)));
    }

    private ResultActions change(String path, String access, Map<String, String> body) throws Exception {
        return mvc.perform(put(path).header(HttpHeaders.AUTHORIZATION, access)
                .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body)));
    }

    private ResultActions login(String email, String password) throws Exception {
        return mvc.perform(post("/api/auth/owners/login").contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("email", email, "password", password))));
    }

    private ResultActions withdraw(String access, String password, boolean confirmStores) throws Exception {
        return mvc.perform(post("/api/auth/owners/me/withdrawal").header(HttpHeaders.AUTHORIZATION, access)
                .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(
                        Map.of("currentPassword", password, "confirmStores", confirmStores))));
    }

    private String loginAccess(String email, String password) throws Exception {
        return readAccess(login(email, password).andExpect(status().isOk()).andReturn().getResponse());
    }

    private String readAccess(MockHttpServletResponse response) throws Exception {
        return "Bearer " + json.readTree(response.getContentAsString()).at("/data/accessToken").asString();
    }

    private static Cookie requireCookie(MockHttpServletResponse response) {
        Cookie cookie = response.getCookie(RefreshCookies.NAME);
        assertThat(cookie).isNotNull();
        return cookie;
    }

    private ResultActions refresh(Cookie cookie) throws Exception {
        return mvc.perform(post("/api/auth/refresh").header(HttpHeaders.ORIGIN, settings.origin()).cookie(cookie));
    }

    private String bearer(LoginSessions.Login login) {
        return "Bearer " + tokens.issue(login.principal()).accessToken();
    }
}
