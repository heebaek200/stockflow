package com.stockflow.stockflow.board;

import com.stockflow.stockflow.account.OwnerFixture;


import static org.assertj.core.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.stockflow.stockflow.board.entity.OwnerPost;
import com.stockflow.stockflow.account.security.LoginSessions;
import com.stockflow.stockflow.account.security.AccountPrincipal;
import com.stockflow.stockflow.account.security.*;
import com.stockflow.stockflow._core.error.*;
import com.stockflow.stockflow.board.dto.BoardRequest;
import com.stockflow.stockflow.board.repository.OwnerPostRepository;
import com.stockflow.stockflow.board.service.OwnerBoardService;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.Future;
import java.util.concurrent.ExecutorService;
import java.time.Instant;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.MvcResult;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.*;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import tools.jackson.databind.ObjectMapper;

/** 격리된 MySQL·Redis에서 권한·검색·원문 보존·부모 잠금을 검증한다. */
@SpringBootTest(properties = "spring.jpa.properties.hibernate.session_factory.statement_inspector="
        + "com.stockflow.stockflow.board.OwnerBoardApiIntegrationTest$PageInspector")
@AutoConfigureMockMvc
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@ActiveProfiles("ci")
@EnabledIfEnvironmentVariable(named = "RUN_FOUNDATION_INTEGRATION", matches = "true")
class OwnerBoardApiIntegrationTest {
    private static final String PATH = "/api/owner-posts";
    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired LoginSessions sessions;
    @Autowired AccessTokens tokens;
    @Autowired ObjectMapper mapper;
    @Autowired OwnerBoardService board;
    @Autowired OwnerPostRepository posts;
    @Autowired PlatformTransactionManager transactions;
    private final List<Long> owners = new ArrayList<>();
    private final List<LoginSessions.Login> logins = new ArrayList<>();

    public static class PageInspector implements org.hibernate.resource.jdbc.spi.StatementInspector {
        static final ThreadLocal<Runnable> beforePage = new ThreadLocal<>();

        @Override
        public String inspect(String sql) {
            Runnable change = beforePage.get();
            if (change != null && sql.contains("FROM owner_post WHERE") && sql.contains("ORDER BY")) {
                beforePage.remove();
                change.run();
            }
            return sql;
        }
    }

    @Test
    void keepsOneSnapshotAcrossAuthorSearchCountPageAndBatchLookup() throws Exception {
        long id = owner("변경 전");
        String auth = login(id, AccountRole.OWNER);
        long post = create(auth, "기존 제목");
        // COUNT 이후 목록 SQL 직전에 다른 연결에서 두 변경을 함께 커밋한다.
        PageInspector.beforePage.set(() -> {
            assertThat(jdbc.queryForObject("SELECT @@session.transaction_isolation", String.class))
                    .isEqualTo("REPEATABLE-READ");
            CompletableFuture.runAsync(() -> new TransactionTemplate(transactions).executeWithoutResult(tx -> {
                jdbc.update("UPDATE owner SET display_name = '변경 후' WHERE id = ?", id);
                jdbc.update("UPDATE owner_post SET title = '새 제목' WHERE id = ?", post);
                jdbc.update("""
                        INSERT INTO owner_post(owner_id,category,title,content,created_at,updated_at)
                        VALUES (?,'FREE','추가 글','추가 원문',UTC_TIMESTAMP(6),UTC_TIMESTAMP(6))
                        """, id);
            })).orTimeout(10, TimeUnit.SECONDS).join();
        });
        try {
            mvc.perform(get(PATH).header("Authorization", auth).param("authorName", "변경 전"))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.data.totalElements").value(1))
                    .andExpect(jsonPath("$.data.items.length()").value(1))
                    .andExpect(jsonPath("$.data.items[0].id").value(post))
                    .andExpect(jsonPath("$.data.items[0].title").value("기존 제목"))
                    .andExpect(jsonPath("$.data.items[0].authorName").value("변경 전"));
            assertThat(PageInspector.beforePage.get()).isNull();
        } finally {
            PageInspector.beforePage.remove();
        }
        mvc.perform(get(PATH).header("Authorization", auth).param("authorName", "변경 후"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.totalElements").value(2))
                .andExpect(jsonPath("$.data.items[0].authorName").value("변경 후"))
                .andExpect(jsonPath("$.data.items[*].title", org.hamcrest.Matchers.containsInAnyOrder("새 제목", "추가 글")));
    }

    @AfterEach
    void cleanup() {
        logins.forEach(l -> sessions.revoke(l.principal()));
        for (long id : owners) {
            jdbc.update("DELETE FROM owner_post_comment WHERE owner_id = ? OR owner_post_id IN (SELECT id FROM owner_post WHERE owner_id = ?)", id, id);
            jdbc.update("DELETE FROM owner_post WHERE owner_id = ?", id);
            jdbc.update("DELETE FROM staff_assignment WHERE staff_id IN (SELECT id FROM staff WHERE owner_id = ?)", id);
            jdbc.update("DELETE FROM staff WHERE owner_id = ?", id);
            jdbc.update("DELETE FROM entitlement WHERE owner_id = ?", id);
            jdbc.update("DELETE FROM payment WHERE owner_id = ?", id);
            jdbc.update("DELETE FROM store WHERE owner_id = ?", id);
            jdbc.update("DELETE FROM owner WHERE id = ?", id);
        }
    }

    @Test
    void allowsOwnersWithoutStoreOrSetupAndAcrossEntitlementStatesAndLimitsDisclosure() throws Exception {
        long first = owner("동명 점주");
        long expired = owner("다른 점주");
        long active = owner("유효 점주");
        entitlement(expired, false);
        entitlement(active, true);
        String a = login(first, AccountRole.OWNER);
        long post = create(a, "공개 글");
        for (long id : List.of(expired, active)) {
            String auth = login(id, AccountRole.OWNER);
            mvc.perform(get(PATH + "/" + post).header("Authorization", auth))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.data.mine").value(false))
                    .andExpect(jsonPath("$.data.authorName").value("동명 점주"))
                    .andExpect(jsonPath("$.data.ownerId").doesNotExist())
                    .andExpect(jsonPath("$.data.email").doesNotExist())
                    .andExpect(jsonPath("$.data.storeId").doesNotExist())
                    .andExpect(jsonPath("$.data.authorRole").doesNotExist());
            mvc.perform(post(PATH + "/" + post + "/comments").header("Authorization", auth)
                    .contentType(MediaType.APPLICATION_JSON).content("{\"content\":\"답글\"}"))
                    .andExpect(status().isCreated()).andExpect(jsonPath("$.data.mine").value(true));
        }
        jdbc.update("UPDATE owner SET display_name = '변경된 이름' WHERE id = ?", first);
        mvc.perform(get(PATH + "/" + post).header("Authorization", a))
                .andExpect(jsonPath("$.data.authorName").value("변경된 이름"));
        String json = mvc.perform(get(PATH).header("Authorization", a)).andReturn().getResponse().getContentAsString();
        assertThat(mapper.readTree(json).get("data").get("items").get(0).propertyNames())
                .containsExactlyInAnyOrder("id", "authorName", "mine", "createdAt", "category", "title");
    }

    @Test
    void rejectsAllNineUnauthenticatedAndStaffRequests() throws Exception {
        long id = owner("점주");
        long staff = staff(id);
        String auth = login(staff, AccountRole.STAFF);
        List<org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder> requests = List.of(
                get(PATH), post(PATH).content(postBody("제목")), get(PATH + "/1"),
                put(PATH + "/1").content(postBody("제목")), delete(PATH + "/1"),
                get(PATH + "/1/comments"), post(PATH + "/1/comments").content("{\"content\":\"댓글\"}"),
                put(PATH + "/1/comments/1").content("{\"content\":\"댓글\"}"), delete(PATH + "/1/comments/1"));
        for (MockHttpServletRequestBuilder request : requests) {
            request.contentType(MediaType.APPLICATION_JSON);
            mvc.perform(request).andExpect(status().isUnauthorized());
            mvc.perform(request.header("Authorization", auth)).andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value("ACCESS_DENIED"));
        }
    }

    @Test
    void enforcesAuthorshipAndCommentParentAndPreservesDeletedOriginals() throws Exception {
        long a = owner("같은 이름"), b = owner("같은 이름");
        String authA = login(a, AccountRole.OWNER), authB = login(b, AccountRole.OWNER);
        long p = create(authA, "원문 제목"), other = create(authA, "다른 글");
        long c = addComment(authB, p, "원문 댓글");
        mvc.perform(put(PATH + "/" + p).header("Authorization", authB).contentType(MediaType.APPLICATION_JSON).content(postBody("침범")))
                .andExpect(status().isForbidden());
        mvc.perform(delete(PATH + "/" + p).header("Authorization", authB)).andExpect(status().isForbidden());
        mvc.perform(put(PATH + "/" + p + "/comments/" + c).header("Authorization", authA)
                .contentType(MediaType.APPLICATION_JSON).content("{\"content\":\"침범\"}")).andExpect(status().isForbidden());
        mvc.perform(delete(PATH + "/" + p + "/comments/" + c).header("Authorization", authA)).andExpect(status().isForbidden());
        mvc.perform(put(PATH + "/" + other + "/comments/" + c).header("Authorization", authB)
                .contentType(MediaType.APPLICATION_JSON).content("{\"content\":\"침범\"}")).andExpect(status().isNotFound());
        mvc.perform(delete(PATH + "/" + other + "/comments/" + c).header("Authorization", authB)).andExpect(status().isNotFound());
        mvc.perform(put(PATH + "/" + p).header("Authorization", authA).contentType(MediaType.APPLICATION_JSON).content(postBody("수정 제목")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.title").value("수정 제목"));
        mvc.perform(put(PATH + "/" + p + "/comments/" + c).header("Authorization", authB)
                .contentType(MediaType.APPLICATION_JSON).content("{\"content\":\"수정 댓글\"}")).andExpect(status().isOk());
        mvc.perform(delete(PATH + "/" + p + "/comments/" + c).header("Authorization", authB))
                .andExpect(status().isNoContent()).andExpect(content().string(""));
        LocalDateTime earlier = jdbc.queryForObject("SELECT deleted_at FROM owner_post_comment WHERE id = ?", LocalDateTime.class, c);
        long alive = addComment(authB, p, "보존 댓글");
        mvc.perform(get(PATH + "/" + p + "/comments").header("Authorization", authA))
                .andExpect(jsonPath("$.data.totalElements").value(1));
        mvc.perform(delete(PATH + "/" + p).header("Authorization", authA)).andExpect(status().isNoContent());
        assertThat(jdbc.queryForObject("SELECT title FROM owner_post WHERE id = ?", String.class, p)).isEqualTo("수정 제목");
        assertThat(jdbc.queryForObject("SELECT content FROM owner_post_comment WHERE id = ?", String.class, alive)).isEqualTo("보존 댓글");
        assertThat(jdbc.queryForObject("SELECT deleted_at FROM owner_post_comment WHERE id = ?", LocalDateTime.class, alive))
                .isEqualTo(jdbc.queryForObject("SELECT deleted_at FROM owner_post WHERE id = ?", LocalDateTime.class, p));
        assertThat(jdbc.queryForObject("SELECT deleted_at FROM owner_post_comment WHERE id = ?", LocalDateTime.class, c)).isEqualTo(earlier);
        for (String path : List.of(PATH + "/" + p, PATH + "/" + p + "/comments"))
            mvc.perform(get(path).header("Authorization", authA)).andExpect(status().isNotFound());
        mvc.perform(post(PATH + "/" + p + "/comments").header("Authorization", authB)
                .contentType(MediaType.APPLICATION_JSON).content("{\"content\":\"추가\"}")).andExpect(status().isNotFound());
        mvc.perform(get(PATH).header("Authorization", authA)).andExpect(jsonPath("$.data.totalElements").value(1));
    }

    @Test
    void listProjectionMatchesEntityUtcTimestamp() throws Exception {
        String auth = login(owner("시간 검증"), AccountRole.OWNER);
        long id = create(auth, "작성 시각");
        jdbc.update("UPDATE owner_post SET created_at = '2026-12-01 16:39:59.123456' WHERE id = ?", id);
        Instant expected = Instant.parse("2026-12-01T16:39:59.123456Z");
        OwnerPost entity = posts.findById(id).orElseThrow();
        OwnerPostRepository.PostRow row = posts.findActivePage(1, 0).getFirst();
        assertThat(row.getId()).isEqualTo(id);
        assertThat(entity.getCreatedAt().toInstant(ZoneOffset.UTC)).isEqualTo(expected);
        assertThat(row.getCreatedAt()).isEqualTo(entity.getCreatedAt());
        mvc.perform(get(PATH).header("Authorization", auth))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.items[0].createdAt").value(expected.toString()));
    }

    @Test
    void listsActivePostsWithCurrentNamesAndExactTotalsAcrossFilters() throws Exception {
        long a = owner("이전 이름"), b = owner("다른 점주");
        String auth = login(a, AccountRole.OWNER);
        long first = create(auth, "교대 첫 글");
        long second = create(login(b, AccountRole.OWNER), "교대 다른 글");
        long last = create(auth, "교대 마지막 글");
        long deleted = create(auth, "교대 삭제 글");
        mvc.perform(delete(PATH + "/" + deleted).header("Authorization", auth)).andExpect(status().isNoContent());
        jdbc.update("UPDATE owner SET display_name = ? WHERE id = ?", "새 이름", a);
        jdbc.update("UPDATE owner_post SET created_at = '2026-12-01 00:00:00' WHERE owner_id IN (?, ?)", a, b);
        for (MockHttpServletRequestBuilder request : List.of(get(PATH), get(PATH).param("title", "교대"))) {
            mvc.perform(request.header("Authorization", auth).param("size", "2"))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.data.totalElements").value(3))
                    .andExpect(jsonPath("$.data.items.length()").value(2))
                    .andExpect(jsonPath("$.data.items[0].id").value(last))
                    .andExpect(jsonPath("$.data.items[0].authorName").value("새 이름"))
                    .andExpect(jsonPath("$.data.items[0].mine").value(true))
                    .andExpect(jsonPath("$.data.items[1].id").value(second))
                    .andExpect(jsonPath("$.data.items[1].authorName").value("다른 점주"))
                    .andExpect(jsonPath("$.data.items[1].mine").value(false))
                    .andExpect(jsonPath("$.data.items[0].ownerId").doesNotExist())
                    .andExpect(jsonPath("$.data.items[0].content").doesNotExist());
        }
        mvc.perform(get(PATH).header("Authorization", auth).param("authorName", "새 이름"))
                .andExpect(jsonPath("$.data.totalElements").value(2))
                .andExpect(jsonPath("$.data.items[0].id").value(last))
                .andExpect(jsonPath("$.data.items[1].id").value(first));
        mvc.perform(get(PATH).header("Authorization", auth).param("authorName", "새 이름").param("page", "1"))
                .andExpect(jsonPath("$.data.totalElements").value(2)).andExpect(jsonPath("$.data.items").isEmpty());
    }

    @Test
    void searchesAllNamesWithExactCaseAndLiteralLikeCharactersAndStablePages() throws Exception {
        long a = owner("Case이름"), b = owner("Case이름"), lower = owner("case이름");
        String auth = login(a, AccountRole.OWNER);
        long first = create(auth, "교대 %_! 역슬래시 \\");
        long second = create(login(b, AccountRole.OWNER), "교대 ABC");
        create(login(lower, AccountRole.OWNER), "다른 제목");
        jdbc.update("UPDATE owner_post SET created_at = '2026-12-01 00:00:00'");
        mvc.perform(get(PATH).header("Authorization", auth).param("authorName", " Case이름 ").param("size", "1"))
                .andExpect(jsonPath("$.data.totalElements").value(2)).andExpect(jsonPath("$.data.items[0].id").value(second))
                .andExpect(jsonPath("$.data.items[0].mine").value(false));
        mvc.perform(get(PATH).header("Authorization", auth).param("authorName", "Case이름").param("size", "1").param("page", "1"))
                .andExpect(jsonPath("$.data.items[0].id").value(first)).andExpect(jsonPath("$.data.items[0].mine").value(true));
        for (String term : List.of("%", "_", "!", "\\", "%_!"))
            mvc.perform(get(PATH).header("Authorization", auth).param("title", term))
                    .andExpect(jsonPath("$.data.totalElements").value(1)).andExpect(jsonPath("$.data.items[0].id").value(first));
        mvc.perform(get(PATH).header("Authorization", auth).param("authorName", "Case")).andExpect(jsonPath("$.data.totalElements").value(0));
        mvc.perform(get(PATH).header("Authorization", auth).param("authorName", "CASE이름")).andExpect(jsonPath("$.data.totalElements").value(0));
        mvc.perform(get(PATH).header("Authorization", auth).param("title", "교대")).andExpect(jsonPath("$.data.totalElements").value(2));
        mvc.perform(get(PATH).header("Authorization", auth).param("title", "abc"))
                .andExpect(jsonPath("$.data.totalElements").value(1)).andExpect(jsonPath("$.data.items[0].id").value(second));
        long c1 = addComment(auth, first, "첫 댓글"), c2 = addComment(auth, first, "다음 댓글");
        jdbc.update("UPDATE owner_post_comment SET created_at = '2026-12-01 00:00:00'");
        for (int page = 0; page < 2; page++)
            mvc.perform(get(PATH + "/" + first + "/comments").header("Authorization", auth).param("size", "1").param("page", "" + page))
                    .andExpect(jsonPath("$.data.items[0].id").value(page == 0 ? c1 : c2));
    }

    @Test
    void validatesPageBoundsForPostsAndCommentsRegardlessOfSize() throws Exception {
        String auth = login(owner("페이지 검증"), AccountRole.OWNER);
        long post = create(auth, "페이지 경계");
        addComment(auth, post, "댓글");
        for (String path : List.of(PATH, PATH + "/" + post + "/comments")) {
            for (String size : List.of("1", "100")) {
                mvc.perform(get(path).header("Authorization", auth).param("page", "21474836").param("size", size))
                        .andExpect(status().isOk()).andExpect(jsonPath("$.data.page").value(21_474_836))
                        .andExpect(jsonPath("$.data.items").isEmpty()).andExpect(jsonPath("$.data.totalElements").value(1));
                for (long page : new long[]{-1, 21_474_837, Long.MAX_VALUE}) {
                    mvc.perform(get(path).header("Authorization", auth).param("page", Long.toString(page)).param("size", size))
                            .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                            .andExpect(jsonPath("$.errors[0].field").value("page"))
                            .andExpect(jsonPath("$.errors[0].code").value("OUT_OF_RANGE"));
                }
            }
        }
    }

    @Test
    void hibernateCategoryColumnRejectsNonCanonicalCodes() {
        long id = owner("말머리 검증");
        assertThat(jdbc.queryForObject("""
                SELECT collation_name FROM information_schema.columns
                WHERE table_schema = DATABASE() AND table_name = 'owner_post' AND column_name = 'category'
                """, String.class)).isEqualTo("utf8mb4_0900_bin");
        OwnerBoardSchemaIntegrationTest.checkCategories(jdbc, id);
    }

    @Test
    void validatesStrictJsonTextLimitsPathsAndSearchConditions() throws Exception {
        String auth = login(owner("검증"), AccountRole.OWNER);
        for (String body : List.of("[]", "{\"category\":1,\"title\":\"제목\",\"content\":\"본문\"}",
                "{\"category\":\"FREE\",\"title\":\"제목\",\"content\":\"본문\",\"ownerId\":1}"))
            mvc.perform(post(PATH).header("Authorization", auth).contentType(MediaType.APPLICATION_JSON).content(body))
                    .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
        for (String title : List.of(" ", "a".repeat(101), "줄\n바꿈"))
            mvc.perform(post(PATH).header("Authorization", auth).contentType(MediaType.APPLICATION_JSON).content(postBody(title)))
                    .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        mvc.perform(post(PATH).header("Authorization", auth).contentType(MediaType.APPLICATION_JSON)
                .content("{\"category\":\"UNKNOWN\",\"title\":\"제목\",\"content\":\"본문\"}")).andExpect(status().isBadRequest());
        mvc.perform(post(PATH).header("Authorization", auth).contentType(MediaType.APPLICATION_JSON)
                .content(mapper.writeValueAsString(Map.of("category", "X".repeat(33), "title", "제목", "content", "본문"))))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.errors[0].code").value("INVALID_VALUE"));
        mvc.perform(post(PATH).header("Authorization", auth).contentType(MediaType.APPLICATION_JSON)
                .content("{\"category\":\"FREE\",\"title\":null,\"content\":\"본문\"}"))
                .andExpect(jsonPath("$.errors[0].code").value("REQUIRED"));
        mvc.perform(post(PATH).header("Authorization", auth).contentType(MediaType.APPLICATION_JSON)
                .content(mapper.writeValueAsString(Map.of("category", "INFO", "title", "제목", "content", "a".repeat(5001)))))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.errors[0].code").value("OUT_OF_RANGE"));
        mvc.perform(post(PATH).header("Authorization", auth).contentType(MediaType.APPLICATION_JSON)
                .content(mapper.writeValueAsString(Map.of("category", "QUESTION", "title", "😀".repeat(100), "content", "a".repeat(5000)))))
                .andExpect(status().isCreated());
        long p = create(auth, "  <b>제목</b>  ");
        mvc.perform(get(PATH + "/" + p).header("Authorization", auth)).andExpect(jsonPath("$.data.title").value("<b>제목</b>"));
        for (String text : List.of(" ", "a".repeat(501)))
            mvc.perform(post(PATH + "/" + p + "/comments").header("Authorization", auth).contentType(MediaType.APPLICATION_JSON)
                    .content(mapper.writeValueAsString(Map.of("content", text)))).andExpect(status().isBadRequest());
        mvc.perform(get(PATH).header("Authorization", auth).param("title", "제목").param("authorName", "검증"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.errors.length()").value(2));
        for (String[] query : List.of(new String[]{"page", "-1"}, new String[]{"size", "0"}, new String[]{"size", "101"},
                new String[]{"page", "abc"}, new String[]{"title", "a".repeat(101)}))
            mvc.perform(get(PATH).header("Authorization", auth).param(query[0], query[1])).andExpect(status().isBadRequest());
        mvc.perform(get(PATH + "/0").header("Authorization", auth)).andExpect(status().isBadRequest());
        mvc.perform(get(PATH + "/abc").header("Authorization", auth)).andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
        mvc.perform(get(PATH).header("Authorization", auth).param("title", " ").param("authorName", " "))
                .andExpect(status().isOk());
    }

    @Test
    void parentDeletionSerializesEveryMutationAndRejectsWaitersAfterCommit() throws Exception {
        long owner = owner("동시성");
        AccountPrincipal principal = new AccountPrincipal(owner, AccountRole.OWNER, "서비스 검증");
        BoardRequest.Post body = new BoardRequest.Post("FREE", "제목", "원문");
        try (ExecutorService pool = Executors.newSingleThreadExecutor()) {
            for (int operation = 0; operation < 5; operation++) {
                long p = board.create(principal, body).id();
                long c = board.addComment(principal, p, new BoardRequest.Comment("댓글")).id();
                int action = operation;
                AtomicReference<Future<?>> future = new java.util.concurrent.atomic.AtomicReference<Future<?>>();
                new TransactionTemplate(transactions).executeWithoutResult(tx -> {
                    jdbc.queryForList("SELECT id FROM owner_post WHERE id = ? FOR UPDATE", p);
                    future.set(pool.submit(() -> {
                        switch (action) {
                            case 0 -> board.addComment(principal, p, new BoardRequest.Comment("추가"));
                            case 1 -> board.editComment(principal, p, c, new BoardRequest.Comment("수정"));
                            case 2 -> board.deleteComment(principal, p, c);
                            case 3 -> board.edit(principal, p, body);
                            case 4 -> board.delete(principal, p);
                            default -> throw new AssertionError();
                        }
                    }));
                    awaitLockWait(p);
                    board.delete(principal, p);
                });
                assertThatThrownBy(() -> future.get().get(5, TimeUnit.SECONDS))
                        .isInstanceOf(ExecutionException.class).hasCauseInstanceOf(BusinessException.class)
                        .satisfies(e -> assertThat(((BusinessException)e.getCause()).code()).isEqualTo(ErrorCode.RESOURCE_NOT_FOUND));
                assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM owner_post_comment WHERE owner_post_id = ? AND deleted_at IS NULL", Long.class, p)).isZero();
            }
        }
    }

    @Test
    void deletionWaitsForCommentRegistrationAndDeletesTheCommittedChild() throws Exception {
        long owner = owner("동시성 반대 순서");
        AccountPrincipal principal = new AccountPrincipal(owner, AccountRole.OWNER, "서비스 검증");
        long p = board.create(principal, new BoardRequest.Post("FREE", "제목", "원문")).id();
        try (ExecutorService pool = Executors.newSingleThreadExecutor()) {
            AtomicReference<Future<?>> future = new java.util.concurrent.atomic.AtomicReference<Future<?>>();
            new TransactionTemplate(transactions).executeWithoutResult(tx -> {
                board.addComment(principal, p, new BoardRequest.Comment("등록 원문"));
                future.set(pool.submit(() -> board.delete(principal, p)));
                awaitLockWait(p);
            });
            future.get().get(5, TimeUnit.SECONDS);
            assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM owner_post_comment WHERE owner_post_id = ? AND deleted_at IS NULL", Long.class, p)).isZero();
            assertThat(jdbc.queryForObject("SELECT content FROM owner_post_comment WHERE owner_post_id = ?", String.class, p)).isEqualTo("등록 원문");
        }
    }

    private void awaitLockWait(long postId) {
        long until = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (System.nanoTime() < until) {
            // 부모 행을 잡은 동안 같은 DB 계정의 다른 연결에서 실행 중인 잠금 쿼리를 확인한다.
            boolean waiting = jdbc.queryForList("SHOW FULL PROCESSLIST").stream()
                    .map(row -> Objects.toString(row.get("Info"), "").toLowerCase(Locale.ROOT))
                    .anyMatch(sql -> sql.contains(" from owner_post ") && sql.contains(".id=" + postId + " for update"));
            if (waiting) return;
            try { Thread.sleep(20); } catch (InterruptedException e) { Thread.currentThread().interrupt(); throw new AssertionError(e); }
        }
        throw new AssertionError("부모 글 잠금 대기를 확인하지 못했습니다.");
    }
    private long owner(String name) {
        String email = UUID.randomUUID() + "@example.test";
        jdbc.update("INSERT INTO owner(id, email, signup_method, password_hash, display_name, created_at, updated_at) VALUES (?, ?, 'EMAIL', 'hash', ?, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6))", OwnerFixture.nextId(jdbc), email, name);
        long id = jdbc.queryForObject("SELECT id FROM owner WHERE email = ?", Long.class, email);
        owners.add(id); return id;
    }
    private String login(long id, AccountRole role) {
        LoginSessions.Login login = sessions.start(id, role); logins.add(login);
        return "Bearer " + tokens.issue(login.principal()).accessToken();
    }
    private long create(String auth, String title) throws Exception {
        MvcResult result = mvc.perform(post(PATH).header("Authorization", auth).contentType(MediaType.APPLICATION_JSON).content(postBody(title)))
                .andExpect(status().isCreated()).andReturn();
        return mapper.readTree(result.getResponse().getContentAsString()).get("data").get("id").longValue();
    }
    private long addComment(String auth, long p, String text) throws Exception {
        MvcResult result = mvc.perform(post(PATH + "/" + p + "/comments").header("Authorization", auth)
                .contentType(MediaType.APPLICATION_JSON).content(mapper.writeValueAsString(Map.of("content", text))))
                .andExpect(status().isCreated()).andReturn();
        return mapper.readTree(result.getResponse().getContentAsString()).get("data").get("id").longValue();
    }
    private String postBody(String title) {
        return mapper.writeValueAsString(Map.of("category", "FREE", "title", title, "content", "  원문 본문  "));
    }
    private long staff(long owner) {
        jdbc.update("INSERT INTO store(owner_id, name, created_at, updated_at) VALUES (?, '점포', UTC_TIMESTAMP(6), UTC_TIMESTAMP(6))", owner);
        long store = jdbc.queryForObject("SELECT id FROM store WHERE owner_id = ?", Long.class, owner);
        String login = UUID.randomUUID().toString();
        jdbc.update("INSERT INTO staff(owner_id, login_id, password_hash, display_name, created_at, updated_at) VALUES (?, ?, 'hash', '점원', UTC_TIMESTAMP(6), UTC_TIMESTAMP(6))", owner, login);
        long id = jdbc.queryForObject("SELECT id FROM staff WHERE login_id = ?", Long.class, login);
        jdbc.update("INSERT INTO staff_assignment(staff_id, store_id, can_view_dashboard, can_correct_receipt, created_at, updated_at) VALUES (?, ?, false, false, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6))", id, store);
        return id;
    }
    private void entitlement(long owner, boolean active) {
        String key = UUID.randomUUID().toString();
        jdbc.update("INSERT INTO payment(owner_id, provider_code, request_key, merchant_order_id, amount, status, requested_at) VALUES (?, 'TOSS_PAY', ?, ?, 9900, 'APPROVED', UTC_TIMESTAMP(6))", owner, key, key);
        long payment = jdbc.queryForObject("SELECT id FROM payment WHERE request_key = ?", Long.class, key);
        jdbc.update("INSERT INTO entitlement(owner_id, payment_id, acquired_at, starts_at, expires_at) VALUES (?, ?, UTC_TIMESTAMP(6), ?, ?)",
                owner, payment, LocalDateTime.now(ZoneOffset.UTC).minusDays(2), LocalDateTime.now(ZoneOffset.UTC).plusDays(active ? 2 : -1));
    }
}

