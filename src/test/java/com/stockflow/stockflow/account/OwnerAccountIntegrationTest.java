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
import jakarta.servlet.http.Cookie;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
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
        MockHttpServletResponse original = login(email, oldPassword).andExpect(status().isOk()).andReturn().getResponse();
        MockHttpServletResponse otherDevice = login(email, oldPassword).andExpect(status().isOk()).andReturn().getResponse();
        String access = readAccess(original);
        String otherEmail = email();
        directOwner(otherEmail, oldPassword);
        MockHttpServletResponse unrelated = login(otherEmail, oldPassword).andExpect(status().isOk()).andReturn().getResponse();
        mvc.perform(get(ME).header(HttpHeaders.AUTHORIZATION, access))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.ownerContext.canChangePassword").value(true));

        change(PASSWORD, access, Map.of("currentPassword", UUID.randomUUID().toString(), "newPassword", newPassword))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("CURRENT_PASSWORD_INVALID"));
        change(PASSWORD, access, Map.of("currentPassword", oldPassword, "newPassword", "가".repeat(25)))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.errors[0].field").value("newPassword"));
        change(PASSWORD, access, Map.of("currentPassword", oldPassword, "newPassword", oldPassword))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.errors[0].code").value("INVALID_VALUE"));
        mvc.perform(get(ME).header(HttpHeaders.AUTHORIZATION, readAccess(otherDevice))).andExpect(status().isOk());

        MockHttpServletResponse changed = change(PASSWORD, access, Map.of("currentPassword", oldPassword, "newPassword", newPassword))
                .andExpect(status().isNoContent()).andReturn().getResponse();
        assertThat(changed.getContentAsString()).isEmpty();
        assertThat(changed.getHeader(HttpHeaders.SET_COOKIE)).contains("HttpOnly", "Secure", "SameSite=Strict");
        Cookie replacement = requireCookie(changed);
        assertThat(replacement.getValue()).isNotEqualTo(requireCookie(original).getValue());
        assertThat(replacement.getValue()).isNotEqualTo(requireCookie(otherDevice).getValue());
        for (MockHttpServletResponse prior : new MockHttpServletResponse[]{original, otherDevice}) {
            mvc.perform(get(ME).header(HttpHeaders.AUTHORIZATION, readAccess(prior)))
                    .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
            refresh(requireCookie(prior)).andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
        }
        MockHttpServletResponse renewed = refresh(replacement).andExpect(status().isOk()).andReturn().getResponse();
        mvc.perform(get(ME).header(HttpHeaders.AUTHORIZATION, readAccess(renewed)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.displayName").value("이메일 점주"));
        mvc.perform(get(ME).header(HttpHeaders.AUTHORIZATION, readAccess(unrelated))).andExpect(status().isOk());
        refresh(requireCookie(unrelated)).andExpect(status().isOk());
        login(email, newPassword).andExpect(status().isOk());
        login(email, oldPassword).andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"));
    }

    @Test
    void deniesSocialPasswordChangesAndStaffUseOfOwnerEndpoints() throws Exception {
        String password = UUID.randomUUID().toString();
        Owner social = owners.saveAndFlush(Owner.socialSignup(email(), "소셜 점주", SignupMethod.NAVER));
        String socialAccess = bearer(sessions.start(social.getId(), AccountRole.OWNER));
        mvc.perform(get(ME).header(HttpHeaders.AUTHORIZATION, socialAccess))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.ownerContext.canChangePassword").value(false));
        Map<String, String> body = Map.of("currentPassword", password, "newPassword", UUID.randomUUID().toString());
        change(PASSWORD, socialAccess, body).andExpect(status().isForbidden());
        assertThat(owners.findById(social.getId()).orElseThrow().getPasswordHash()).isNull();

        Staff member = staff.saveAndFlush(Staff.create(social, UUID.randomUUID().toString(), "점원",
                passwords.encode(password)));
        String staffAccess = bearer(sessions.start(member.getId(), AccountRole.STAFF, member.getAccountUuid(), member.getAuthVersion()));
        change(PASSWORD, staffAccess, body).andExpect(status().isForbidden());
        change(DISPLAY_NAME, staffAccess, Map.of("displayName", "변경 시도")).andExpect(status().isForbidden());
    }

    @Test
    void logoutRevokesBothAccessTokenAndRefreshCookie() throws Exception {
        String email = email();
        String password = UUID.randomUUID().toString();
        directOwner(email, password);
        MockHttpServletResponse signedIn = login(email, password).andExpect(status().isOk()).andReturn().getResponse();
        String access = "Bearer " + json.readTree(signedIn.getContentAsString()).at("/data/accessToken").asString();
        Cookie refresh = signedIn.getCookie(RefreshCookies.NAME);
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
