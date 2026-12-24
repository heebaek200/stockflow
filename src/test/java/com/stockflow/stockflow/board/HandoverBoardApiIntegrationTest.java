package com.stockflow.stockflow.board;

import com.stockflow.stockflow.account.OwnerFixture;


import static org.assertj.core.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import com.stockflow.stockflow.account.security.LoginSessions;
import com.stockflow.stockflow.account.security.AccountPrincipal;
import com.stockflow.stockflow.account.security.*;
import com.stockflow.stockflow.board.dto.*;
import com.stockflow.stockflow.board.service.HandoverBoardService;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.Future;
import java.util.concurrent.ExecutorService;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.*;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.ObjectMapper;

/** 실제 MySQL·Redis에서 점포 격리·현재 권한·작성자 및 부모 잠금 계약을 검증한다. */
@SpringBootTest(properties = {"spring.jpa.properties.hibernate.generate_statistics=true",
        "spring.jpa.properties.hibernate.session_factory.statement_inspector=com.stockflow.stockflow.board.HandoverBoardApiIntegrationTest$SqlInspector"})
@AutoConfigureMockMvc
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@ActiveProfiles("ci")
@EnabledIfEnvironmentVariable(named = "RUN_FOUNDATION_INTEGRATION", matches = "true")
class HandoverBoardApiIntegrationTest {
    @org.springframework.test.context.bean.override.mockito.MockitoSpyBean
    com.stockflow.stockflow.account.service.StoreAuthorization authorization;
    public static class SqlInspector implements org.hibernate.resource.jdbc.spi.StatementInspector {
        static final ThreadLocal<List<String>> queries = new ThreadLocal<>();
        @Override public String inspect(String sql) {
            if (queries.get() != null) queries.get().add(sql);
            return sql;
        }
    }
    @Autowired jakarta.persistence.EntityManagerFactory entityManagerFactory;
    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired LoginSessions sessions;
    @Autowired AccessTokens tokens;
    @Autowired ObjectMapper mapper;
    @Autowired HandoverBoardService board;
    @Autowired PlatformTransactionManager transactions;
    private final List<Long> owners = new ArrayList<>();
    private final List<LoginSessions.Login> logins = new ArrayList<>();

    @AfterEach
    void cleanup() {
        SqlInspector.queries.remove();
        logins.forEach(l -> sessions.revoke(l.principal()));
        for (long id : owners) {
            jdbc.update("DELETE FROM handover_post_comment WHERE handover_post_id IN (SELECT p.id FROM handover_post p JOIN store s ON s.id=p.store_id WHERE s.owner_id=?)", id);
            jdbc.update("DELETE FROM handover_post WHERE store_id IN (SELECT id FROM store WHERE owner_id=?)", id);
            jdbc.update("DELETE FROM staff_assignment WHERE staff_id IN (SELECT id FROM staff WHERE owner_id=?)", id);
            jdbc.update("DELETE FROM staff WHERE owner_id=?", id);
            jdbc.update("DELETE FROM entitlement WHERE owner_id=?", id);
            jdbc.update("DELETE FROM payment WHERE owner_id=?", id);
            jdbc.update("DELETE FROM store WHERE owner_id=?", id);
            jdbc.update("DELETE FROM owner WHERE id=?", id);
        }
    }
    @Test
    void measuresTwentyRowsWithOneAndTwentyAuthors() throws Exception {
        for (int authors : new int[]{1, 20}) {
            long o = owner("측정 점주"), st = store(o);
            String auth = login(o, AccountRole.OWNER);
            long first = 0;
            for (int i = 0; i < authors; i++) {
                long member = staff(o, st, "측정 점원 " + i);
                for (int j = i; j < 20; j += authors) {
                    jdbc.update("INSERT INTO handover_post(store_id,author_staff_id,category,title,content,created_at,updated_at) VALUES(?,?,'GENERAL','측정 글','목록에서 불필요한 본문',UTC_TIMESTAMP(6),UTC_TIMESTAMP(6))", st, member);
                    long postId = jdbc.queryForObject("SELECT MAX(id) FROM handover_post WHERE store_id=?",Long.class, st);
                    if (first == 0) first = postId;
                    jdbc.update("INSERT INTO handover_post_comment(handover_post_id,author_staff_id,content,created_at,updated_at) VALUES(?,?,'측정 댓글',UTC_TIMESTAMP(6),UTC_TIMESTAMP(6))", first, member);
                }
            }
            Statistics stats = entityManagerFactory.unwrap(org.hibernate.SessionFactory.class).getStatistics();
            stats.clear();
            SqlInspector.queries.set(new ArrayList<>());
            mvc.perform(get(path(st)).header("Authorization", auth)).andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.items.length()").value(20));
            long posts = boardStatements(stats);
            String summarySql = SqlInspector.queries.get().stream()
                    .filter(sql -> sql.contains("FROM handover_post p") && sql.contains("ORDER BY")).findFirst().orElseThrow();
            assertThat(summarySql.toLowerCase(Locale.ROOT)).doesNotContain("content", "p.*");
            assertThat(SqlInspector.queries.get().stream().filter(sql -> sql.toLowerCase(Locale.ROOT).contains(" from store ")).count()).isOne();
            SqlInspector.queries.get().clear();
            stats.clear();
            mvc.perform(get(path(st)+"/"+first+"/comments").header("Authorization", auth)).andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.items.length()").value(20));
            long comments = boardStatements(stats);
            String commentSql = SqlInspector.queries.get().stream().filter(sql -> sql.contains("handover_post_comment") && sql.contains("order by")).findFirst().orElseThrow();
            assertThat(commentSql).contains("left join owner", "left join staff");
            assertThat(SqlInspector.queries.get().stream().filter(sql -> sql.toLowerCase(Locale.ROOT).contains(" from store ")).count()).isOne();
            SqlInspector.queries.remove();
            System.out.println("SQL_COUNTS authors="+authors+" boardPosts="+posts+" boardComments="+comments);
            assertThat(posts).isEqualTo(3);
            assertThat(comments).isEqualTo(4);
        }
    }

    /** 점주 UUID 인증 조회가 요청당 한 번인지 확인하고 게시판 쿼리 수와 분리한다. */
    private long boardStatements(Statistics stats) {
        long authentication = SqlInspector.queries.get().stream()
                .map(sql -> sql.toLowerCase(Locale.ROOT))
                .filter(sql -> sql.contains(" from owner ") && sql.contains("account_uuid"))
                .count();
        assertThat(authentication).isOne();
        return stats.getPrepareStatementCount() - authentication;
    }

    @Test
    void authorizesEachOfSixRequestsOnceBeforeValidation() throws Exception {
        long o = owner("인가 검증"), st = store(o);
        String a = login(o, AccountRole.OWNER);
        long p = create(a, st, "원문");
        long c = addComment(a, st, p, "댓글");
        for (MockHttpServletRequestBuilder request : List.of(get(path(st)), post(path(st)).content(body("추가")),
                put(path(st)+"/"+p).content(body("수정")), get(path(st)+"/"+p+"/comments"),
                post(path(st)+"/"+p+"/comments").content("{\"content\":\"추가\"}"),
                put(path(st)+"/"+p+"/comments/"+c).content("{\"content\":\"수정\"}"))) {
            org.mockito.Mockito.clearInvocations(authorization);
            mvc.perform(request.header("Authorization", a).contentType(MediaType.APPLICATION_JSON)).andExpect(status().is2xxSuccessful());
            org.mockito.Mockito.verify(authorization, org.mockito.Mockito.times(1)).require(
                    org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.eq(st), org.mockito.ArgumentMatchers.any());
        }
        long member = staff(o, st, "점원");
        String b = login(member, AccountRole.STAFF);
        entitlement(o, false);
        // 실제 만료 상태의 권한 오류가 검색 중복·페이지 범위·본문 필드 오류보다 우선한다.
        for (boolean revoked : List.of(false, true)) {
            if (revoked) jdbc.update("UPDATE staff_assignment SET deleted_at=UTC_TIMESTAMP(6) WHERE staff_id=?", member);
            for (MockHttpServletRequestBuilder request : invalidRequests(st, p, c)) {
                org.mockito.Mockito.clearInvocations(authorization);
                boolean read = request.buildRequest(new org.springframework.mock.web.MockServletContext()).getMethod().equals("GET");
                mvc.perform(request.header("Authorization", b).contentType(MediaType.APPLICATION_JSON))
                        .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value(revoked || read ? "ACCESS_DENIED" : "ENTITLEMENT_REQUIRED"));
                org.mockito.Mockito.verify(authorization, org.mockito.Mockito.times(1)).require(
                        org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.eq(st), org.mockito.ArgumentMatchers.any());
            }
        }
        String outsider = login(owner("범위 밖 점주"), AccountRole.OWNER);
        for (MockHttpServletRequestBuilder request : invalidRequests(st, p, c)) {
            mvc.perform(request.header("Authorization", outsider).contentType(MediaType.APPLICATION_JSON)).andExpect(status().isNotFound());
        }
        for (MockHttpServletRequestBuilder request : invalidRequests(st, p, c)) {
            mvc.perform(request.header("Authorization", a).contentType(MediaType.APPLICATION_JSON)).andExpect(status().isBadRequest());
        }
        mvc.perform(get(path(st)).header("Authorization", a).param("title", "제목").param("authorName", "이름").param("page", "-1"))
                .andExpect(jsonPath("$.errors.length()").value(2)).andExpect(jsonPath("$.errors[0].field").value("title"))
                .andExpect(jsonPath("$.errors[1].field").value("authorName"));
        mvc.perform(get(path(st)+"/0/comments").header("Authorization", a).param("page", "-1"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.errors[0].field").value("page"));
        mvc.perform(put(path(st)+"/0").header("Authorization", a).contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.errors[0].field").value("category"));
    }

    private List<org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder> invalidRequests(long st, long p, long c) {
        return List.of(get(path(st)).param("page", "-1").param("title", "x").param("authorName", "y"),
                post(path(st)).content("{}"), put(path(st)+"/"+p).content("{}"),
                get(path(st)+"/"+p+"/comments").param("page", "-1"),
                post(path(st)+"/"+p+"/comments").content("{\"content\":123}"),
                put(path(st)+"/"+p+"/comments/"+c).content("{\"content\":\"　\"}"));
    }

    @Test
    void fetchesCommentAuthorsWithStablePagesRolesAndDeletedNames() throws Exception {
        long o = owner("같은 이름"), st = store(o);
        entitlement(o, true);
        long s = staff(o, st, "같은 이름");
        String a = login(o, AccountRole.OWNER), b = login(s, AccountRole.STAFF);
        long p = create(a, st, "글");
        long c1 = addComment(a, st, p, "첫 댓글"), c2 = addComment(b, st, p, "둘째 댓글");
        mvc.perform(get(path(st)+"/"+p+"/comments").header("Authorization", b).param("size", "1"))
                .andExpect(jsonPath("$.data.totalElements").value(2)).andExpect(jsonPath("$.data.items.length()").value(1))
                .andExpect(jsonPath("$.data.items[0].id").value(c1)).andExpect(jsonPath("$.data.items[0].authorRole").value("OWNER"))
                .andExpect(jsonPath("$.data.items[0].mine").value(false));
        mvc.perform(get(path(st)+"/"+p+"/comments").header("Authorization", b).param("size", "1").param("page", "1"))
                .andExpect(jsonPath("$.data.items[0].id").value(c2)).andExpect(jsonPath("$.data.items[0].authorRole").value("STAFF"))
                .andExpect(jsonPath("$.data.items[0].mine").value(true));
        jdbc.update("UPDATE staff SET deleted_at=UTC_TIMESTAMP(6),auth_version=auth_version+1 WHERE id=?", s);
        mvc.perform(get(path(st)+"/"+p+"/comments").header("Authorization", a).param("size", "1").param("page", "1"))
                .andExpect(jsonPath("$.data.totalElements").value(2)).andExpect(jsonPath("$.data.items[0].authorName").value("삭제된 점원"))
                .andExpect(jsonPath("$.data.items[0].authorRole").value("STAFF")).andExpect(jsonPath("$.data.items[0].mine").value(false));
    }
    @Test
    void allowsPriorPostsAndKeepsStaffChangesAndAllEditsAuthorOnly() throws Exception {
        long o = owner("동명이인"), store = store(o);
        String a = login(o, AccountRole.OWNER);
        long p = create(a, store, "배정 이전");
        entitlement(o, true);
        long s1 = staff(o, store, "동명이인"), s2 = staff(o, store, "다음 근무자");
        String b = login(s1, AccountRole.STAFF), c = login(s2, AccountRole.STAFF);
        mvc.perform(get(path(store) + "/" + p).header("Authorization", b))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.mine").value(false))
                .andExpect(jsonPath("$.data.authorRole").value("OWNER"));
        long own = create(b, store, "점원 글");
        long comment = addComment(c, store, own, "다음 근무자 댓글");
        mvc.perform(put(path(store)+"/"+own).header("Authorization", b).contentType(MediaType.APPLICATION_JSON).content(body("수정")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.authorRole").value("STAFF"));
        for (String auth : List.of(a, b)) {
            mvc.perform(put(path(store)+"/"+own+"/comments/"+comment).header("Authorization", auth)
                    .contentType(MediaType.APPLICATION_JSON).content("{\"content\":\"침범\"}")).andExpect(status().isForbidden());
        }
        mvc.perform(delete(path(store)+"/"+own+"/comments/"+comment).header("Authorization", b)).andExpect(status().isForbidden());
        mvc.perform(put(path(store)+"/"+own).header("Authorization", a).contentType(MediaType.APPLICATION_JSON).content(body("침범"))).andExpect(status().isForbidden());
        mvc.perform(put(path(store)+"/"+p).header("Authorization", b).contentType(MediaType.APPLICATION_JSON).content(body("침범"))).andExpect(status().isForbidden());
        mvc.perform(put(path(store)+"/"+own+"/comments/"+comment).header("Authorization", c)
                .contentType(MediaType.APPLICATION_JSON).content("{\"content\":\"수정 댓글\"}")).andExpect(status().isOk());
        mvc.perform(delete(path(store)+"/"+own+"/comments/"+comment).header("Authorization", c)).andExpect(status().isNoContent());
        assertThat(jdbc.queryForObject("SELECT deleted_by_owner_id FROM handover_post_comment WHERE id=?", Long.class, comment)).isNull();
        mvc.perform(get(path(store)+"/"+own).header("Authorization", a)).andExpect(status().isOk());
        long staffDeleted = create(b, store, "점원 삭제 대상");
        long child = addComment(c, store, staffDeleted, "함께 삭제되는 댓글");
        mvc.perform(delete(path(store)+"/"+staffDeleted).header("Authorization", b)).andExpect(status().isNoContent());
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM handover_post p
                JOIN handover_post_comment c ON c.handover_post_id = p.id
                WHERE c.id = ?
                  AND p.deleted_at = c.deleted_at
                  AND p.deleted_by_owner_id IS NULL
                  AND c.deleted_by_owner_id IS NULL
                """, Long.class, child)).isEqualTo(1);
        jdbc.update("UPDATE entitlement SET expires_at=DATE_SUB(UTC_TIMESTAMP(6),INTERVAL 1 DAY) WHERE owner_id=?", o);
        create(a, store, "만료 점주 작성");
        mvc.perform(delete(path(store)+"/"+own).header("Authorization", b)).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ENTITLEMENT_REQUIRED"));
        mvc.perform(delete(path(store)+"/"+own).header("Authorization", a)).andExpect(status().isNoContent());
    }

    @Test
    void ownerModeratesActiveAndDeletedStaffContentThroughAllEntitlementStates() throws Exception {
        long owner = owner("점주"), store = store(owner), member = staff(owner, store, "점원");
        String auth = login(owner, AccountRole.OWNER);
        for (String state : List.of("first", "active", "expired")) {
            if (state.equals("active")) entitlement(owner, true);
            if (state.equals("expired")) {
                jdbc.update("UPDATE entitlement SET expires_at=DATE_SUB(UTC_TIMESTAMP(6), INTERVAL 1 DAY) WHERE owner_id=?", owner);
                jdbc.update("UPDATE staff SET deleted_at=UTC_TIMESTAMP(6), auth_version=auth_version+1 WHERE id=?", member);
            }
            // 이전에 작성된 기록이 남은 상태를 각 이용권 상태에서 검증한다.
            jdbc.update("""
                    INSERT INTO handover_post (store_id, author_staff_id, category, title, content, created_at, updated_at)
                    VALUES (?, ?, 'GENERAL', '점원 글', '글 원문', UTC_TIMESTAMP(6), UTC_TIMESTAMP(6))
                    """, store, member);
            long post = jdbc.queryForObject("SELECT MAX(id) FROM handover_post WHERE store_id=?", Long.class, store);
            for (String content : List.of("댓글 원문", "하위 댓글 원문")) {
                jdbc.update("""
                        INSERT INTO handover_post_comment (handover_post_id, author_staff_id, content, created_at, updated_at)
                        VALUES (?, ?, ?, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6))
                        """, post, member, content);
            }
            List<Long> ids = jdbc.queryForList("SELECT id FROM handover_post_comment WHERE handover_post_id=? ORDER BY id", Long.class, post);
            long first = ids.getFirst(), remaining = ids.getLast();
            String url = path(store) + "/" + post;
            mvc.perform(get(path(store)).header("Authorization", auth))
                    .andExpect(jsonPath("$.data.items[0].mine").value(false))
                    .andExpect(jsonPath("$.data.items[0].canDelete").value(true));
            mvc.perform(get(url).header("Authorization", auth))
                    .andExpect(jsonPath("$.data.mine").value(false)).andExpect(jsonPath("$.data.canDelete").value(true));
            mvc.perform(get(url + "/comments").header("Authorization", auth))
                    .andExpect(jsonPath("$.data.items[0].mine").value(false))
                    .andExpect(jsonPath("$.data.items[0].canDelete").value(true));
            mvc.perform(delete(url + "/comments/" + first).header("Authorization", auth)).andExpect(status().isNoContent());
            mvc.perform(get(url + "/comments").header("Authorization", auth))
                    .andExpect(jsonPath("$.data.items[0].id").value(remaining)).andExpect(jsonPath("$.data.totalElements").value(1));
            var originalDeletion = jdbc.queryForMap("SELECT deleted_at, deleted_by_owner_id, content, author_staff_id FROM handover_post_comment WHERE id=?", first);
            assertThat(originalDeletion).containsEntry("deleted_by_owner_id", owner)
                    .containsEntry("content", "댓글 원문").containsEntry("author_staff_id", member);
            mvc.perform(delete(url).header("Authorization", auth)).andExpect(status().isNoContent());
            mvc.perform(get(url).header("Authorization", auth)).andExpect(status().isNotFound());
            mvc.perform(get(path(store)).header("Authorization", auth)).andExpect(jsonPath("$.data.totalElements").value(0));
            assertThat(jdbc.queryForMap("SELECT deleted_at, deleted_by_owner_id, content, author_staff_id FROM handover_post_comment WHERE id=?", first))
                    .isEqualTo(originalDeletion);
            var deletedPost = jdbc.queryForMap("SELECT deleted_at, deleted_by_owner_id, content, author_staff_id FROM handover_post WHERE id=?", post);
            assertThat(deletedPost).containsEntry("deleted_by_owner_id", owner)
                    .containsEntry("content", "글 원문").containsEntry("author_staff_id", member);
            assertThat(jdbc.queryForMap("SELECT deleted_at, deleted_by_owner_id, content, author_staff_id FROM handover_post_comment WHERE id=?", remaining))
                    .containsEntry("deleted_at", deletedPost.get("deleted_at")).containsEntry("deleted_by_owner_id", owner)
                    .containsEntry("content", "하위 댓글 원문").containsEntry("author_staff_id", member);
        }
    }
    @Test
    void hibernateSchemaRejectsUnknownDeletionOwnerOnPostsAndComments() throws Exception {
        long owner = owner("점주"), store = store(owner);
        String auth = login(owner, AccountRole.OWNER);
        long post = create(auth, store, "인수인계 글");
        long comment = addComment(auth, store, post, "인수인계 댓글");
        long unknownOwnerId = -1;
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM owner WHERE id = ?", Long.class, unknownOwnerId)).isZero();

        assertThatThrownBy(() -> jdbc.update("""
                UPDATE handover_post
                   SET deleted_at = UTC_TIMESTAMP(6)
                     , deleted_by_owner_id = ?
                 WHERE id = ?
                """, unknownOwnerId, post))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasStackTraceContaining("fk_handover_post_deleted_by_owner");
        assertThatThrownBy(() -> jdbc.update("""
                UPDATE handover_post_comment
                   SET deleted_at = UTC_TIMESTAMP(6)
                     , deleted_by_owner_id = ?
                 WHERE id = ?
                """, unknownOwnerId, comment))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasStackTraceContaining("fk_handover_comment_deleted_by_owner");
    }

    @Test
    void isolatesCountsSearchDetailsChangesAndCommentParents() throws Exception {
        long o = owner("같은 점주"), aStore = store(o), bStore = store(o), other = owner("다른 점주"), foreign = store(other);
        String a = login(o, AccountRole.OWNER), outsider = login(other, AccountRole.OWNER);
        long p = create(a, aStore, "공통 제목"), otherPost = create(a, aStore, "다른 글");
        long b = create(a, bStore, "공통 제목");
        long comment = addComment(a, bStore, b, "범위 밖 댓글");
        for (String filter : List.of("", "&title=공통", "&authorName=같은 점주")) {
            mvc.perform(get(path(aStore)).header("Authorization", a).param("title", filter.contains("title") ? "공통" : "")
                    .param("authorName", filter.contains("authorName") ? "같은 점주" : ""))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.data.totalElements").value(filter.contains("title") ? 1 : 2));
        }
        for (String auth : List.of(a, outsider)) {
            long scope = auth.equals(a) ? aStore : foreign;
            mvc.perform(get(path(scope)+"/"+b).header("Authorization", auth)).andExpect(status().isNotFound());
            mvc.perform(get(path(scope)+"/"+b+"/comments").header("Authorization", auth)).andExpect(status().isNotFound());
            mvc.perform(put(path(scope)+"/"+b).header("Authorization", auth).contentType(MediaType.APPLICATION_JSON).content(body("침범"))).andExpect(status().isNotFound());
            mvc.perform(delete(path(scope)+"/"+b).header("Authorization", auth)).andExpect(status().isNotFound());
            mvc.perform(post(path(scope)+"/"+b+"/comments").header("Authorization", auth).contentType(MediaType.APPLICATION_JSON).content("{\"content\":\"침범\"}")).andExpect(status().isNotFound());
            mvc.perform(put(path(scope)+"/"+p+"/comments/"+comment).header("Authorization", auth).contentType(MediaType.APPLICATION_JSON).content("{\"content\":\"침범\"}")).andExpect(status().isNotFound());
            mvc.perform(delete(path(scope)+"/"+p+"/comments/"+comment).header("Authorization", auth)).andExpect(status().isNotFound());
        }
        long sameStoreComment = addComment(a, aStore, otherPost, "다른 부모");
        mvc.perform(delete(path(aStore)+"/"+p+"/comments/"+sameStoreComment).header("Authorization", a)).andExpect(status().isNotFound());
        mvc.perform(put(path(aStore)+"/"+p+"/comments/"+sameStoreComment).header("Authorization", a)
                .contentType(MediaType.APPLICATION_JSON).content("{\"content\":\"침범\"}")).andExpect(status().isNotFound());
        mvc.perform(delete(path(bStore)+"/"+b).header("Authorization", outsider)).andExpect(status().isNotFound());
        mvc.perform(delete(path(bStore)+"/"+b+"/comments/"+comment).header("Authorization", outsider)).andExpect(status().isNotFound());
        mvc.perform(get(path(foreign)).header("Authorization", a)).andExpect(status().isNotFound());
        assertThat(jdbc.queryForObject("SELECT content FROM handover_post_comment WHERE id=?", String.class, comment)).isEqualTo("범위 밖 댓글");
        assertThat(jdbc.queryForObject("SELECT title FROM handover_post WHERE id=?", String.class, b)).isEqualTo("공통 제목");
        entitlement(o, true);
        long s = staff(o, aStore, "점원");
        mvc.perform(get(path(bStore)).header("Authorization", login(s, AccountRole.STAFF))).andExpect(status().isNotFound());
    }
    @Test
    void appliesCurrentEntitlementAssignmentDeletionAndAccountStoreName() throws Exception {
        long o = owner("점주"), st = store(o), member = staff(o, st, "점원");
        String a = login(o, AccountRole.OWNER), b = login(member, AccountRole.STAFF);
        long p = create(a, st, "글");
        for (boolean purchased : List.of(false, true)) {
            if (purchased) entitlement(o, false);
            denyAll(b, st, p, 403, true);
            mvc.perform(get(path(st)).header("Authorization", b)).andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("ACCESS_DENIED"));
            mvc.perform(post(path(st)).header("Authorization", b).contentType(MediaType.APPLICATION_JSON).content(body("글")))
                    .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("ENTITLEMENT_REQUIRED"));
            mvc.perform(get("/api/auth/me").header("Authorization", b)).andExpect(status().isOk()).andExpect(jsonPath("$.data.staffContext.storeName").isEmpty());
        }
        jdbc.update("UPDATE entitlement SET expires_at=DATE_ADD(UTC_TIMESTAMP(6),INTERVAL 1 DAY) WHERE owner_id=?", o);
        mvc.perform(get("/api/auth/me").header("Authorization", b)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.staffContext.storeName").value("인수인계 점포")).andExpect(jsonPath("$.data.staffContext.canViewDashboard").value(false));
        mvc.perform(get("/api/stores/"+st).header("Authorization", b)).andExpect(status().isForbidden());
        long staffPost = create(b, st, "기록");
        jdbc.update("UPDATE staff_assignment SET deleted_at=UTC_TIMESTAMP(6),can_view_dashboard=false,can_correct_receipt=false WHERE staff_id=?", member);
        mvc.perform(get(path(st)).header("Authorization", b)).andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("ACCESS_DENIED"));
        mvc.perform(post(path(st)+"/"+p+"/comments").header("Authorization", b).contentType(MediaType.APPLICATION_JSON).content("{\"content\":\"댓글\"}"))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("ACCESS_DENIED"));
        mvc.perform(get("/api/auth/me").header("Authorization", b)).andExpect(status().isForbidden());
        denyAll(b, st, p, 403, false);
        assertThat(jdbc.queryForObject("SELECT deleted_at IS NULL FROM handover_post WHERE id=?", Boolean.class, staffPost)).isTrue();
        jdbc.update("UPDATE staff SET deleted_at=UTC_TIMESTAMP(6),auth_version=auth_version+1 WHERE id=?", member);
        mvc.perform(get(path(st)).header("Authorization", b)).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/auth/me").header("Authorization", b)).andExpect(status().isUnauthorized());
        denyAll(b, st, p, 401, false);
    }
    @Test
    void searchesSameNamesAndOnlyReplacementNameAfterStaffDeletion() throws Exception {
        long o = owner("Same"), st = store(o);
        entitlement(o, true);
        long s = staff(o, st, "Same");
        String a = login(o, AccountRole.OWNER), b = login(s, AccountRole.STAFF);
        long p = create(a, st, "点%_"), q = create(b, st, "점원 글");
        long comment = addComment(b, st, p, "점원 댓글");
        mvc.perform(get(path(st)).header("Authorization", b).param("authorName", "Same"))
                .andExpect(jsonPath("$.data.items[0].mine").value(true)).andExpect(jsonPath("$.data.items[0].authorRole").value("STAFF"))
                .andExpect(jsonPath("$.data.items[1].mine").value(false)).andExpect(jsonPath("$.data.items[1].authorRole").value("OWNER"));
        mvc.perform(get(path(st)).header("Authorization", a).param("authorName", "Same")).andExpect(jsonPath("$.data.totalElements").value(2))
                .andExpect(jsonPath("$.data.items[0].mine").value(false)).andExpect(jsonPath("$.data.items[1].mine").value(true));
        mvc.perform(get(path(st)).header("Authorization", a).param("authorName", "same")).andExpect(jsonPath("$.data.totalElements").value(0));
        mvc.perform(get(path(st)).header("Authorization", a).param("title", "%_")).andExpect(jsonPath("$.data.totalElements").value(1));
        jdbc.update("UPDATE staff SET deleted_at=UTC_TIMESTAMP(6),auth_version=auth_version+1 WHERE id=?", s);
        mvc.perform(get(path(st)).header("Authorization", a).param("authorName", "Same")).andExpect(jsonPath("$.data.totalElements").value(1));
        mvc.perform(get(path(st)).header("Authorization", a).param("authorName", "삭제된 점원"))
                .andExpect(jsonPath("$.data.totalElements").value(1)).andExpect(jsonPath("$.data.items[0].authorName").value("삭제된 점원"));
        mvc.perform(get(path(st)+"/"+q).header("Authorization", a)).andExpect(jsonPath("$.data.authorName").value("삭제된 점원"))
                .andExpect(jsonPath("$.data.authorStaffId").doesNotExist());
        mvc.perform(get(path(st)+"/"+p+"/comments").header("Authorization", a)).andExpect(jsonPath("$.data.items[0].authorName").value("삭제된 점원"));
        String fresh = login(staff(o, st, "Same"), AccountRole.STAFF);
        mvc.perform(get(path(st)+"/"+q).header("Authorization", fresh))
                .andExpect(jsonPath("$.data.mine").value(false)).andExpect(jsonPath("$.data.canDelete").value(false));
        mvc.perform(get(path(st)+"/"+p+"/comments").header("Authorization", fresh))
                .andExpect(jsonPath("$.data.items[0].mine").value(false)).andExpect(jsonPath("$.data.items[0].canDelete").value(false));
        mvc.perform(put(path(st)+"/"+q).header("Authorization", fresh).contentType(MediaType.APPLICATION_JSON).content(body("침범")))
                .andExpect(status().isForbidden());
        mvc.perform(put(path(st)+"/"+p+"/comments/"+comment).header("Authorization", fresh)
                .contentType(MediaType.APPLICATION_JSON).content("{\"content\":\"침범\"}")).andExpect(status().isForbidden());
        mvc.perform(delete(path(st)+"/"+q).header("Authorization", fresh)).andExpect(status().isForbidden());
        mvc.perform(delete(path(st)+"/"+p+"/comments/"+comment).header("Authorization", fresh)).andExpect(status().isForbidden());
    }
    @Test
    void validatesStrictInputPagingAndPreservesDeletedOriginals() throws Exception {
        long o = owner("검증"), st = store(o);
        String a = login(o, AccountRole.OWNER);
        for (String category : List.of("GENERAL", "INVENTORY", "FACILITY", "CUSTOMER_SERVICE")) {
            mvc.perform(post(path(st)).header("Authorization", a).contentType(MediaType.APPLICATION_JSON)
                    .content(mapper.writeValueAsString(Map.of("category", category, "title", "😀".repeat(100), "content", "😀".repeat(5000)))))
                    .andExpect(status().isCreated());
        }
        for (Map<String,Object> fields : List.<Map<String,Object>>of(
                Map.of("category", "general", "title", "제목", "content", "본문"),
                Map.of("category", "GENERAL", "title", "x".repeat(101), "content", "본문"),
                Map.of("category", "GENERAL", "title", "제목", "content", "x".repeat(5001)),
                Map.of("category", "GENERAL", "title", "제목", "content", "　 "),
                Map.of("category", "GENERAL", "title", "줄\n바꿈", "content", "본문"),
                Map.of("category", "GENERAL", "title", "제목", "content", "본문", "authorName", "위조"))) {
            mvc.perform(post(path(st)).header("Authorization", a).contentType(MediaType.APPLICATION_JSON).content(mapper.writeValueAsString(fields))).andExpect(status().isBadRequest());
        }
        mvc.perform(get(path(st)).header("Authorization", a).param("title", "제목").param("authorName", "검증")).andExpect(status().isBadRequest());
        for (String page : List.of("-1", "21474837", "9223372036854775807")) {
            mvc.perform(get(path(st)).header("Authorization", a).param("page", page)).andExpect(status().isBadRequest());
        }
        mvc.perform(get(path(st)).header("Authorization", a).param("page", "21474836")).andExpect(status().isOk()).andExpect(jsonPath("$.data.items").isEmpty());
        long p = create(a, st, "원문");
        mvc.perform(post(path(st)+"/"+p+"/comments").header("Authorization", a).contentType(MediaType.APPLICATION_JSON)
                .content(mapper.writeValueAsString(Map.of("content", "😀".repeat(501))))).andExpect(status().isBadRequest());
        for (String page : List.of("-1", "21474837", "9223372036854775807"))
            mvc.perform(get(path(st)+"/"+p+"/comments").header("Authorization", a).param("page", page)).andExpect(status().isBadRequest());
        mvc.perform(get(path(st)+"/"+p+"/comments").header("Authorization", a).param("page", "21474836")).andExpect(status().isOk());
        long boundary = addComment(a, st, p, "😀".repeat(500));
        mvc.perform(delete(path(st)+"/"+p+"/comments/"+boundary).header("Authorization", a)).andExpect(status().isNoContent());
        assertThat(jdbc.queryForObject("SELECT content FROM handover_post_comment WHERE id=?", String.class, boundary)).isEqualTo("😀".repeat(500));
        long c = addComment(a, st, p, "원문 댓글");
        mvc.perform(delete(path(st)+"/"+p).header("Authorization", a)).andExpect(status().isNoContent());
        mvc.perform(get(path(st)+"/"+p).header("Authorization", a)).andExpect(status().isNotFound());
        mvc.perform(get(path(st)+"/"+p+"/comments").header("Authorization", a)).andExpect(status().isNotFound());
        mvc.perform(post(path(st)+"/"+p+"/comments").header("Authorization", a).contentType(MediaType.APPLICATION_JSON).content("{\"content\":\"늦은 댓글\"}")).andExpect(status().isNotFound());
        assertThat(jdbc.queryForObject("SELECT content FROM handover_post WHERE id=?", String.class, p)).isEqualTo("원문 본문");
        assertThat(jdbc.queryForObject("SELECT content FROM handover_post_comment WHERE id=?", String.class, c)).isEqualTo("원문 댓글");
        assertThat(jdbc.queryForObject("SELECT p.deleted_at=c.deleted_at FROM handover_post p JOIN handover_post_comment c ON c.handover_post_id=p.id WHERE c.id=?", Boolean.class, c)).isTrue();
    }
    @Test
    void rejectsAllNineUnauthenticatedRequests() throws Exception {
        for (MockHttpServletRequestBuilder request : List.of(get(path(1)), post(path(1)).content(body("글")), get(path(1)+"/1"), put(path(1)+"/1").content(body("글")),
                delete(path(1)+"/1"), get(path(1)+"/1/comments"), post(path(1)+"/1/comments").content("{\"content\":\"댓글\"}"),
                put(path(1)+"/1/comments/1").content("{\"content\":\"댓글\"}"), delete(path(1)+"/1/comments/1"))) {
            mvc.perform(request.contentType(MediaType.APPLICATION_JSON)).andExpect(status().isUnauthorized());
        }
    }
    @Test
    void serializesParentDeletionAndCommentCreationInBothOrders() throws Exception {
        long o = owner("잠금"), st = store(o);
        AccountPrincipal principal = new AccountPrincipal(o, AccountRole.OWNER, "서비스 검증");
        for (boolean deletingFirst : List.of(true, false)) {
            long p = board.create(principal, st, () -> new HandoverRequest.Post("GENERAL", "제목", "원문")).id();
            try (ExecutorService pool = Executors.newSingleThreadExecutor()) {
                AtomicReference<Future<?>> future = new java.util.concurrent.atomic.AtomicReference<Future<?>>();
                new TransactionTemplate(transactions).executeWithoutResult(tx -> {
                    if (deletingFirst) board.delete(principal, st, p);
                    else board.addComment(principal, st, p, () -> new BoardRequest.Comment("등록 원문"));
                    future.set(pool.submit(() -> {
                        if (deletingFirst) assertThatThrownBy(() -> board.addComment(principal, st, p, () -> new BoardRequest.Comment("늦은 댓글")))
                                .isInstanceOf(com.stockflow.stockflow._core.error.BusinessException.class);
                        else board.delete(principal, st, p);
                    }));
                    awaitLockWait(p);
                });
                future.get().get(10, TimeUnit.SECONDS);
                assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM handover_post_comment WHERE handover_post_id=? AND deleted_at IS NULL", Long.class, p)).isZero();
                if (!deletingFirst) assertThat(jdbc.queryForObject("SELECT content FROM handover_post_comment WHERE handover_post_id=?", String.class, p)).isEqualTo("등록 원문");
            }
        }
    }

    private enum DeleteTarget { POST, COMMENT }

    private record Deletion(LocalDateTime deletedAt, Long deletedByOwnerId) {}

    @ParameterizedTest(name = "{0} 동시 삭제 시 먼저 삭제한 {1}의 시각과 실행자를 보존한다")
    @CsvSource({"POST, OWNER", "POST, STAFF", "COMMENT, OWNER", "COMMENT, STAFF"})
    void concurrentDeletesPreserveFirstDeletion(DeleteTarget target, AccountRole firstRole) throws Exception {
        long ownerId = owner("점주"), storeId = store(ownerId);
        entitlement(ownerId, true);
        String ownerAuth = login(ownerId, AccountRole.OWNER);
        String authorAuth = login(staff(ownerId, storeId, "작성자"), AccountRole.STAFF);
        String firstAuth = firstRole == AccountRole.OWNER ? ownerAuth : authorAuth;
        String secondAuth = firstRole == AccountRole.OWNER ? authorAuth : ownerAuth;

        long postId = create(authorAuth, storeId, "동시 삭제 대상");
        long commentId = addComment(authorAuth, storeId, postId, "작성자 댓글");
        long otherId = addComment(ownerAuth, storeId, postId, "점주 댓글");
        long previousId = addComment(authorAuth, storeId, postId, "기존 삭제 이력");
        String postUrl = path(storeId) + "/" + postId;
        mvc.perform(delete(postUrl + "/comments/" + previousId).header("Authorization", secondAuth))
                .andExpect(status().isNoContent());
        Deletion previous = deletion(DeleteTarget.COMMENT, previousId);

        long targetId = target == DeleteTarget.POST ? postId : commentId;
        String url = target == DeleteTarget.POST ? postUrl : postUrl + "/comments/" + commentId;
        Deletion first;
        try (ExecutorService pool = Executors.newSingleThreadExecutor()) {
            Future<ResultActions> second;
            // 첫 요청의 변경을 DB에 반영하되, 두 번째 요청이 같은 글의 잠금을 기다릴 때까지 커밋을 보류한다.
            TransactionStatus tx = transactions.getTransaction(TransactionDefinition.withDefaults());
            try {
                mvc.perform(delete(url).header("Authorization", firstAuth)).andExpect(status().isNoContent());
                tx.flush();
                first = deletion(target, targetId);
                assertThat(first.deletedAt()).isNotNull();
                assertThat(first.deletedByOwnerId()).isEqualTo(firstRole == AccountRole.OWNER ? ownerId : null);
                second = pool.submit(() -> mvc.perform(delete(url).header("Authorization", secondAuth)));
                awaitLockWait(postId);
                transactions.commit(tx);
            } finally {
                if (!tx.isCompleted()) transactions.rollback(tx);
            }
            second.get(10, TimeUnit.SECONDS).andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.code").value("RESOURCE_NOT_FOUND"));
        }

        Deletion expectedForOthers = target == DeleteTarget.POST ? first : new Deletion(null, null);
        assertThat(deletion(DeleteTarget.POST, postId)).isEqualTo(expectedForOthers);
        assertThat(deletion(DeleteTarget.COMMENT, commentId)).isEqualTo(first);
        assertThat(deletion(DeleteTarget.COMMENT, otherId)).isEqualTo(expectedForOthers);
        assertThat(deletion(DeleteTarget.COMMENT, previousId)).isEqualTo(previous);
    }

    private Deletion deletion(DeleteTarget target, long id) {
        String sql = target == DeleteTarget.POST
                ? "SELECT deleted_at, deleted_by_owner_id FROM handover_post WHERE id = ?"
                : "SELECT deleted_at, deleted_by_owner_id FROM handover_post_comment WHERE id = ?";
        return jdbc.queryForObject(sql, (rs, row) -> new Deletion(
                rs.getObject("deleted_at", LocalDateTime.class), rs.getObject("deleted_by_owner_id", Long.class)), id);
    }

    private void denyAll(String auth, long st, long p, int statusCode, boolean entitlement) throws Exception {
        for (MockHttpServletRequestBuilder request : List.of(get(path(st)), get(path(st)+"/"+p), get(path(st)+"/"+p+"/comments"),
                post(path(st)).content(body("글")), put(path(st)+"/"+p).content(body("글")), delete(path(st)+"/"+p),
                post(path(st)+"/"+p+"/comments").content("{\"content\":\"댓글\"}"),
                put(path(st)+"/"+p+"/comments/1").content("{\"content\":\"댓글\"}"), delete(path(st)+"/"+p+"/comments/1"))) {
            String code = statusCode == 401 ? "UNAUTHENTICATED"
                    : entitlement && !request.buildRequest(new org.springframework.mock.web.MockServletContext()).getMethod().equals("GET")
                      ? "ENTITLEMENT_REQUIRED" : "ACCESS_DENIED";
            mvc.perform(request.header("Authorization", auth).contentType(MediaType.APPLICATION_JSON))
                    .andExpect(status().is(statusCode)).andExpect(jsonPath("$.code").value(code));
        }
    }
    private void awaitLockWait(long postId) {
        long until = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (System.nanoTime() < until) {
            if (jdbc.queryForList("SHOW FULL PROCESSLIST").stream().map(r -> Objects.toString(r.get("Info"), "").toLowerCase(Locale.ROOT))
                    .anyMatch(sql -> sql.contains(" from handover_post ") && sql.contains(".id=" + postId + " ")
                            && sql.contains("for update"))) return;
            try { Thread.sleep(20); } catch (InterruptedException e) { Thread.currentThread().interrupt(); throw new AssertionError(e); }
        }
        throw new AssertionError("부모 글 " + postId + "의 잠금 대기를 확인하지 못했습니다.");
    }
    private String path(long st) { return "/api/stores/"+st+"/handover-posts"; }
    private String body(String title) { return mapper.writeValueAsString(Map.of("category", "GENERAL", "title", title, "content", "  원문 본문  ")); }
    private long create(String auth, long st, String title) throws Exception {
        return result(mvc.perform(post(path(st)).header("Authorization", auth).contentType(MediaType.APPLICATION_JSON).content(body(title))).andExpect(status().isCreated()).andReturn());
    }
    private long addComment(String auth, long st, long p, String content) throws Exception {
        return result(mvc.perform(post(path(st)+"/"+p+"/comments").header("Authorization", auth).contentType(MediaType.APPLICATION_JSON)
                .content(mapper.writeValueAsString(Map.of("content", content)))).andExpect(status().isCreated()).andReturn());
    }
    private long result(MvcResult r) throws Exception { return mapper.readTree(r.getResponse().getContentAsString()).get("data").get("id").longValue(); }
    private long owner(String name) {
        String email = UUID.randomUUID()+"@example.test";
        jdbc.update("INSERT INTO owner(id, email,signup_method,password_hash,display_name,created_at,updated_at) VALUES(?, ?,'EMAIL','hash',?,UTC_TIMESTAMP(6),UTC_TIMESTAMP(6))", OwnerFixture.nextId(jdbc), email, name);
        long id = jdbc.queryForObject("SELECT id FROM owner WHERE email=?", Long.class, email);
        owners.add(id); return id;
    }
    private long store(long owner) {
        String name = "인수인계 점포";
        jdbc.update("INSERT INTO store(owner_id,name,created_at,updated_at) VALUES(?,?,UTC_TIMESTAMP(6),UTC_TIMESTAMP(6))", owner, name);
        return jdbc.queryForObject("SELECT MAX(id) FROM store WHERE owner_id=?", Long.class, owner);
    }
    private long staff(long owner, long st, String name) {
        String login = UUID.randomUUID().toString();
        jdbc.update("INSERT INTO staff(owner_id,login_id,password_hash,display_name,created_at,updated_at) VALUES(?,?,'hash',?,UTC_TIMESTAMP(6),UTC_TIMESTAMP(6))", owner, login, name);
        long id = jdbc.queryForObject("SELECT id FROM staff WHERE login_id=?", Long.class, login);
        jdbc.update("INSERT INTO staff_assignment(staff_id,store_id,can_view_dashboard,can_correct_receipt,created_at,updated_at) VALUES(?,?,false,false,UTC_TIMESTAMP(6),UTC_TIMESTAMP(6))", id, st);
        return id;
    }
    private String login(long id, AccountRole role) {
        LoginSessions.Login l = sessions.start(id, role); logins.add(l);
        return "Bearer "+tokens.issue(l.principal()).accessToken();
    }
    private void entitlement(long owner, boolean active) {
        String key = UUID.randomUUID().toString();
        jdbc.update("INSERT INTO payment(owner_id,provider_code,request_key,merchant_order_id,amount,status,requested_at) VALUES(?,'TOSS_PAY',?,?,9900,'APPROVED',UTC_TIMESTAMP(6))", owner,key,key);
        long p = jdbc.queryForObject("SELECT id FROM payment WHERE request_key=?", Long.class,key);
        jdbc.update("INSERT INTO entitlement(owner_id,payment_id,acquired_at,starts_at,expires_at) VALUES(?,?,UTC_TIMESTAMP(6),?,?)",
                owner,p,LocalDateTime.now(ZoneOffset.UTC).minusDays(2),LocalDateTime.now(ZoneOffset.UTC).plusDays(active?2:-1));
    }
}
