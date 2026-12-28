package com.stockflow.stockflow.translation;

import static org.assertj.core.api.Assertions.*;
import static com.stockflow.stockflow.translation.entity.TranslationResourceType.*;
import com.stockflow.stockflow._core.error.BusinessException;
import com.stockflow.stockflow._core.error.ErrorCode;
import com.stockflow.stockflow.account.security.*;
import com.stockflow.stockflow.board.dto.*;
import com.stockflow.stockflow.board.service.*;
import com.stockflow.stockflow.inventory.dto.InventoryRequest.ItemValues;
import com.stockflow.stockflow.inventory.enums.*;
import com.stockflow.stockflow.inventory.service.InventoryService;
import com.stockflow.stockflow.translation.dto.TranslationKey;
import com.stockflow.stockflow.translation.entity.TranslationResourceType;
import com.stockflow.stockflow.translation.service.TranslationStorage;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** 전용 MySQL·Redis에서 저장과 기존 업무 수정·삭제의 직접 영향만 검증한다. 공급자는 호출하지 않는다. */
@SpringBootTest(properties="stockflow.ai.enabled=false")
@ActiveProfiles("ci")
@EnabledIfEnvironmentVariable(named="RUN_TRANSLATION_STORAGE_TESTS",matches="true")
class TranslationStorageIntegrationTest {
    @Autowired TranslationStorage storage;
    @Autowired OwnerBoardService ownerBoard;
    @Autowired HandoverBoardService handover;
    @Autowired InventoryService inventory;
    @Autowired JdbcTemplate jdbc;
    @Autowired PlatformTransactionManager transactions;
    // 테스트에서만 사용하는 시간이며 실제 작업 임대 정책의 기본값이 아니다.
    private static final Duration TEST_LEASE=Duration.ofMinutes(5);
    private record Fixture(AccountPrincipal principal,long store,Map<TranslationResourceType,Long> ids) {}

    @ParameterizedTest
    @EnumSource(TranslationResourceType.class)
    void editsVersionAndInvalidateEveryLanguageAndPolicyInSameTransaction(TranslationResourceType type) {
        var fixture=fixture();
        var key=key(fixture,type,1,"en","policy-v1");
        long first=seed(fixture.principal(),key);
        long second=seed(fixture.principal(),key(fixture,type,1,"ja","policy-v2"));
        edit(fixture,type,"바뀐 원문");
        assertThat(version(type,fixture.ids().get(type))).isEqualTo(2);
        assertThat(storage.findReusable(fixture.principal(),key)).isEmpty();
        assertThat(jdbc.queryForList("SELECT status FROM translation_entry WHERE id IN (?,?)",String.class,first,second))
                .containsOnly("INVALID");
        assertThat(jdbc.queryForObject("SELECT invalidated_at IS NOT NULL FROM translation_entry WHERE id=?",Boolean.class,first)).isTrue();
        assertThat(storage.findOrCreate(fixture.principal(),key(fixture,type,2,"en","policy-v1"))).isPresent();
    }

    @ParameterizedTest
    @EnumSource(TranslationResourceType.class)
    void deletingSourceImmediatelyExcludesStoredAndDelayedResults(TranslationResourceType type) {
        var fixture=fixture();
        var key=key(fixture,type,1,"en","policy-v1");
        long id=seed(fixture.principal(),key);
        var pending=key(fixture,type,1,"ja","policy-v1");
        storage.findOrCreate(fixture.principal(),pending);
        var delayed=storage.claim(fixture.principal(),pending,TEST_LEASE).orElseThrow();
        delete(fixture,type);
        assertThat(storage.findReusable(fixture.principal(),key)).isEmpty();
        assertThat(storage.complete(fixture.principal(),delayed,"폐기할 지연 응답")).isFalse();
        assertThat(jdbc.queryForObject("SELECT status FROM translation_entry WHERE id=?",String.class,id)).isEqualTo("INVALID");
        assertThat(jdbc.queryForObject("SELECT deleted_at IS NOT NULL FROM "+type.table()+" WHERE id=?",Boolean.class,fixture.ids().get(type))).isTrue();
    }

    @ParameterizedTest
    @EnumSource(value=TranslationResourceType.class,names={"OWNER_POST","HANDOVER_POST"})
    void parentDeletionInvalidatesAllChildCommentsAndBlocksTheirDelayedSaves(TranslationResourceType parent) {
        var fixture=fixture();
        var child=parent==OWNER_POST ? OWNER_COMMENT : HANDOVER_COMMENT;
        var completed=key(fixture,child,1,"en","policy-v1");
        long id=seed(fixture.principal(),completed);
        var pending=key(fixture,child,1,"zh-CN","policy-v1");
        storage.findOrCreate(fixture.principal(),pending);
        var lease=storage.claim(fixture.principal(),pending,TEST_LEASE).orElseThrow();
        delete(fixture,parent);
        assertThat(storage.findReusable(fixture.principal(),completed)).isEmpty();
        assertThat(storage.complete(fixture.principal(),lease,"늦은 댓글 번역")).isFalse();
        assertThat(jdbc.queryForObject("SELECT status FROM translation_entry WHERE id=?",String.class,id)).isEqualTo("INVALID");
    }

    @Test
    void categoryPriceAndIdenticalTextKeepVersionAndRollbackRestoresSourceAndTranslation() {
        var fixture=fixture();
        var key=key(fixture,OWNER_POST,1,"en","policy-v1");
        seed(fixture.principal(),key);
        ownerBoard.edit(fixture.principal(),fixture.ids().get(OWNER_POST),new BoardRequest.Post("INFO","원문 제목","원문 내용"));
        inventory.update(fixture.principal(),fixture.store(),fixture.ids().get(ITEM),itemValues("원문 품목",200L));
        ownerBoard.editComment(fixture.principal(),fixture.ids().get(OWNER_POST),fixture.ids().get(OWNER_COMMENT),new BoardRequest.Comment("원문 댓글"));
        assertThat(version(OWNER_POST,fixture.ids().get(OWNER_POST))).isEqualTo(1);
        assertThat(version(OWNER_COMMENT,fixture.ids().get(OWNER_COMMENT))).isEqualTo(1);
        assertThat(version(ITEM,fixture.ids().get(ITEM))).isEqualTo(1);
        assertThat(storage.findReusable(fixture.principal(),key)).contains("검증된 번역");
        new TransactionTemplate(transactions).executeWithoutResult(tx -> {
            edit(fixture,OWNER_POST,"롤백할 제목");
            tx.setRollbackOnly();
        });
        assertThat(version(OWNER_POST,fixture.ids().get(OWNER_POST))).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT title FROM owner_post WHERE id=?",String.class,fixture.ids().get(OWNER_POST))).isEqualTo("원문 제목");
        assertThat(storage.findReusable(fixture.principal(),key)).contains("검증된 번역");
        assertThat(jdbc.queryForObject("SELECT default_sale_unit_price FROM item WHERE id=?",Long.class,fixture.ids().get(ITEM))).isEqualTo(200);
    }

    @Test
    void uniqueKeyDeduplicatesConcurrentCreationAndSeparatesFieldsLanguagesAndPolicies() throws Exception {
        var fixture=fixture();
        var key=key(fixture,OWNER_POST,1,"en","policy-v1");
        Set<Long> ids=new HashSet<>();
        try(var pool=Executors.newFixedThreadPool(6)) {
            var results=new ArrayList<Future<Long>>();
            for(int i=0;i<18;i++) results.add(pool.submit(() -> storage.findOrCreate(fixture.principal(),key).orElseThrow()));
            for(var result:results) ids.add(result.get(20,TimeUnit.SECONDS));
        }
        assertThat(ids).hasSize(1);
        long id=ids.iterator().next();
        var content=new TranslationKey(OWNER_POST,key.resourceId(),"content",1,"en","policy-v1");
        assertThat(storage.findOrCreate(fixture.principal(),content).orElseThrow()).isNotEqualTo(id);
        assertThat(storage.findOrCreate(fixture.principal(),key(fixture,OWNER_POST,1,"ja","policy-v1")).orElseThrow()).isNotEqualTo(id);
        assertThat(storage.findOrCreate(fixture.principal(),key(fixture,OWNER_POST,1,"en","POLICY-v1")).orElseThrow()).isNotEqualTo(id);
        assertThatThrownBy(() -> jdbc.update("""
                INSERT INTO translation_entry(resource_type,resource_id,field_name,source_version,target_language,policy_version,
                  requested_by_type,requested_by_id,status,created_at,updated_at)
                SELECT resource_type,resource_id,field_name,source_version,target_language,policy_version,
                  requested_by_type,requested_by_id,status,created_at,updated_at FROM translation_entry WHERE id=?
                """,id)).isInstanceOf(org.springframework.dao.DataAccessException.class);
        edit(fixture,OWNER_POST,"새 버전 제목");
        assertThat(storage.findOrCreate(fixture.principal(),key(fixture,OWNER_POST,2,"en","policy-v1")).orElseThrow()).isNotEqualTo(id);
    }

    @Test
    void expiredLeaseOldFenceAndWrongOwnerCannotStoreAndClaimDoesNotCountProviderCalls() {
        var fixture=fixture();
        var key=key(fixture,OWNER_POST,1,"en","policy-v1");
        long id=storage.findOrCreate(fixture.principal(),key).orElseThrow();
        var first=storage.claim(fixture.principal(),key,TEST_LEASE).orElseThrow();
        assertThat(storage.claim(fixture.principal(),key,TEST_LEASE)).isEmpty();
        jdbc.update("UPDATE translation_entry SET lease_until=UTC_TIMESTAMP(6)-INTERVAL 1 MICROSECOND WHERE id=?",id);
        assertThat(storage.complete(fixture.principal(),first,"만료 응답")).isFalse();
        var second=storage.claim(fixture.principal(),key,TEST_LEASE).orElseThrow();
        assertThat(second.fence()).isGreaterThan(first.fence());
        assertThat(storage.complete(fixture.principal(),first,"이전 세대 응답")).isFalse();
        var wrong=new TranslationStorage.Lease(second.entryId(),key,"다른 소유 토큰",second.fence());
        assertThat(storage.complete(fixture.principal(),wrong,"다른 작업 응답")).isFalse();
        var other=fixture();
        assertThat(storage.complete(other.principal(),second,"다른 요청 계정 응답")).isFalse();
        assertThat(storage.complete(fixture.principal(),second,"정상 응답")).isTrue();
        assertThat(storage.complete(fixture.principal(),second,"중복 응답")).isFalse();
        assertThat(storage.findReusable(fixture.principal(),key)).contains("정상 응답");
        assertThat(jdbc.queryForObject("SELECT attempt_count FROM translation_entry WHERE id=?",Integer.class,id)).isZero();
    }

    @Test
    void sourceVersionAndParentStateAreCheckedEvenIfInvalidationWasMissed() {
        var fixture=fixture();
        var key=key(fixture,OWNER_COMMENT,1,"en","policy-v1");
        seed(fixture.principal(),key);
        jdbc.update("UPDATE owner_post SET deleted_at=UTC_TIMESTAMP(6) WHERE id=?",fixture.ids().get(OWNER_POST));
        assertThat(storage.findReusable(fixture.principal(),key)).isEmpty();
        var itemKey=key(fixture,ITEM,1,"en","policy-v1");
        storage.findOrCreate(fixture.principal(),itemKey);
        var lease=storage.claim(fixture.principal(),itemKey,TEST_LEASE).orElseThrow();
        jdbc.update("UPDATE item SET translation_source_version=2 WHERE id=?",fixture.ids().get(ITEM));
        assertThat(storage.complete(fixture.principal(),lease,"이전 품목 버전")).isFalse();
    }

    @Test
    void revokedReadAccessBlocksReuseAndCompletionWithoutChangingOriginalPermissionPolicy() {
        var fixture=fixture();
        var staff=staff(fixture);
        var key=key(fixture,HANDOVER_POST,1,"en","policy-v1");
        seed(staff,key);
        assertThat(storage.findReusable(staff,key)).isPresent();
        var pending=key(fixture,HANDOVER_POST,1,"ja","policy-v1");
        storage.findOrCreate(staff,pending);
        var lease=storage.claim(staff,pending,TEST_LEASE).orElseThrow();
        jdbc.update("UPDATE staff_assignment SET deleted_at=UTC_TIMESTAMP(6) WHERE staff_id=?",staff.accountId());
        assertThatThrownBy(() -> storage.findReusable(staff,key)).isInstanceOf(BusinessException.class)
                .satisfies(error -> assertThat(((BusinessException)error).code()).isEqualTo(ErrorCode.ACCESS_DENIED));
        assertThatThrownBy(() -> storage.complete(staff,lease,"권한 회수 후 응답")).isInstanceOf(BusinessException.class);
        assertThat(jdbc.queryForObject("SELECT translated_text FROM translation_entry WHERE id=?",String.class,lease.entryId())).isNull();
        assertThatThrownBy(() -> storage.findReusable(staff,key(fixture,OWNER_POST,1,"en","policy-v1")))
                .isInstanceOf(BusinessException.class);
    }

    @Test
    void completionWaitsForSourceChangeAndDiscardsOldVersionAfterCommit() throws Exception {
        var fixture=fixture();
        var key=key(fixture,OWNER_POST,1,"en","policy-v1");
        storage.findOrCreate(fixture.principal(),key);
        var lease=storage.claim(fixture.principal(),key,TEST_LEASE).orElseThrow();
        CountDownLatch changed=new CountDownLatch(1),release=new CountDownLatch(1),saving=new CountDownLatch(1);
        try(var pool=Executors.newFixedThreadPool(2)) {
            var edit=pool.submit(() -> new TransactionTemplate(transactions).executeWithoutResult(tx -> {
                jdbc.update("UPDATE owner_post SET title='경합 원문',translation_source_version=2 WHERE id=?",key.resourceId());
                changed.countDown(); await(release);
            }));
            try {
                assertThat(changed.await(10,TimeUnit.SECONDS)).isTrue();
                var save=pool.submit(() -> { saving.countDown(); return storage.complete(fixture.principal(),lease,"오래된 응답"); });
                assertThat(saving.await(10,TimeUnit.SECONDS)).isTrue();
                assertThatThrownBy(() -> save.get(150,TimeUnit.MILLISECONDS)).isInstanceOf(TimeoutException.class);
                release.countDown(); edit.get(10,TimeUnit.SECONDS);
                assertThat(save.get(10,TimeUnit.SECONDS)).isFalse();
            } finally { release.countDown(); }
        }
    }

    @Test
    void parentDeleteWaitsForCompletionAndInvalidatesTheCommittedChildResult() throws Exception {
        var fixture=fixture();
        var key=key(fixture,HANDOVER_COMMENT,1,"en","policy-v1");
        storage.findOrCreate(fixture.principal(),key);
        var lease=storage.claim(fixture.principal(),key,TEST_LEASE).orElseThrow();
        CountDownLatch saved=new CountDownLatch(1),release=new CountDownLatch(1),deleting=new CountDownLatch(1);
        try(var pool=Executors.newFixedThreadPool(2)) {
            var save=pool.submit(() -> new TransactionTemplate(transactions).executeWithoutResult(tx -> {
                assertThat(storage.complete(fixture.principal(),lease,"먼저 저장된 응답")).isTrue();
                saved.countDown(); await(release);
            }));
            try {
                assertThat(saved.await(10,TimeUnit.SECONDS)).isTrue();
                var deletion=pool.submit(() -> { deleting.countDown(); delete(fixture,HANDOVER_POST); });
                assertThat(deleting.await(10,TimeUnit.SECONDS)).isTrue();
                assertThatThrownBy(() -> deletion.get(150,TimeUnit.MILLISECONDS)).isInstanceOf(TimeoutException.class);
                release.countDown(); save.get(10,TimeUnit.SECONDS); deletion.get(10,TimeUnit.SECONDS);
            } finally { release.countDown(); }
        }
        assertThat(storage.findReusable(fixture.principal(),key)).isEmpty();
        assertThat(jdbc.queryForObject("SELECT status FROM translation_entry WHERE id=?",String.class,lease.entryId())).isEqualTo("INVALID");
    }

    @Test
    void cleanupLeaseTableHasUniqueJobAndDefaultFenceWithoutRunningScheduler() {
        String job="test-cleanup-"+UUID.randomUUID();
        jdbc.update("INSERT INTO translation_cleanup_lease(job_key) VALUES (?)",job);
        var row=jdbc.queryForMap("SELECT * FROM translation_cleanup_lease WHERE job_key=?",job);
        assertThat(((Number)row.get("fence")).longValue()).isZero();
        assertThat(row.get("lease_owner")).isNull();
        assertThat(row.get("lease_until")).isNull();
        assertThat(row.get("last_completed_at")).isNull();
        assertThatThrownBy(() -> jdbc.update("INSERT INTO translation_cleanup_lease(job_key) VALUES (?)",job))
                .isInstanceOf(org.springframework.dao.DataAccessException.class);
    }

    private long seed(AccountPrincipal principal,TranslationKey key) {
        long id=storage.findOrCreate(principal,key).orElseThrow();
        var lease=storage.claim(principal,key,TEST_LEASE).orElseThrow();
        assertThat(storage.complete(principal,lease,"검증된 번역")).isTrue();
        return id;
    }
    private TranslationKey key(Fixture fixture,TranslationResourceType type,long version,String language,String policy) {
        return new TranslationKey(type,fixture.ids().get(type),type==ITEM ? "name" : type.parentTable()!=null ? "content" : "title",version,language,policy);
    }
    private long version(TranslationResourceType type,long id) {
        return jdbc.queryForObject("SELECT translation_source_version FROM "+type.table()+" WHERE id=?",Long.class,id);
    }
    private void edit(Fixture f,TranslationResourceType type,String content) {
        long id=f.ids().get(type);
        switch(type) {
            case OWNER_POST -> ownerBoard.edit(f.principal(),id,new BoardRequest.Post("FREE",content,"원문 내용"));
            case OWNER_COMMENT -> ownerBoard.editComment(f.principal(),f.ids().get(OWNER_POST),id,new BoardRequest.Comment(content));
            case HANDOVER_POST -> handover.edit(f.principal(),f.store(),id,() -> new HandoverRequest.Post("GENERAL",content,"원문 내용"));
            case HANDOVER_COMMENT -> handover.editComment(f.principal(),f.store(),f.ids().get(HANDOVER_POST),id,() -> new BoardRequest.Comment(content));
            case ITEM -> inventory.update(f.principal(),f.store(),id,itemValues(content,100L));
        }
    }
    private void delete(Fixture f,TranslationResourceType type) {
        long id=f.ids().get(type);
        switch(type) {
            case OWNER_POST -> ownerBoard.delete(f.principal(),id);
            case OWNER_COMMENT -> ownerBoard.deleteComment(f.principal(),f.ids().get(OWNER_POST),id);
            case HANDOVER_POST -> handover.delete(f.principal(),f.store(),id);
            case HANDOVER_COMMENT -> handover.deleteComment(f.principal(),f.store(),f.ids().get(HANDOVER_POST),id);
            case ITEM -> inventory.delete(f.principal(),f.store(),id);
        }
    }
    private static ItemValues itemValues(String name,Long price) { return new ItemValues(name,InventoryUnit.EA,ItemKind.INGREDIENT,price,null,null); }
    private Fixture fixture() {
        String email=UUID.randomUUID()+"@example.test";
        jdbc.update("INSERT INTO owner(email,signup_method,password_hash,display_name,created_at,updated_at) VALUES (?,'EMAIL','synthetic-hash','저장 검증 점주',UTC_TIMESTAMP(6),UTC_TIMESTAMP(6))",email);
        long owner=jdbc.queryForObject("SELECT id FROM owner WHERE email=?",Long.class,email);
        String payment=UUID.randomUUID().toString();
        jdbc.update("INSERT INTO payment(owner_id,provider_code,request_key,merchant_order_id,amount,status,requested_at,approved_at) VALUES (?,'KAKAOPAY',?,?,9900,'APPROVED',UTC_TIMESTAMP(6),UTC_TIMESTAMP(6))",owner,payment,payment);
        long paymentId=jdbc.queryForObject("SELECT id FROM payment WHERE merchant_order_id=?",Long.class,payment);
        jdbc.update("INSERT INTO entitlement(owner_id,payment_id,acquired_at,starts_at,expires_at) VALUES (?,?,UTC_TIMESTAMP(6),UTC_TIMESTAMP(6)-INTERVAL 1 DAY,UTC_TIMESTAMP(6)+INTERVAL 29 DAY)",owner,paymentId);
        jdbc.update("INSERT INTO store(owner_id,name,created_at,updated_at) VALUES (?,'저장 검증 점포',UTC_TIMESTAMP(6),UTC_TIMESTAMP(6))",owner);
        long store=jdbc.queryForObject("SELECT id FROM store WHERE owner_id=?",Long.class,owner);
        var p=new AccountPrincipal(owner,AccountRole.OWNER,"storage-test");
        Map<TranslationResourceType,Long> ids=new EnumMap<>(TranslationResourceType.class);
        long post=ownerBoard.create(p,new BoardRequest.Post("FREE","원문 제목","원문 내용")).id();
        ids.put(OWNER_POST,post);
        ids.put(OWNER_COMMENT,ownerBoard.addComment(p,post,new BoardRequest.Comment("원문 댓글")).id());
        long hand=handover.create(p,store,() -> new HandoverRequest.Post("GENERAL","원문 제목","원문 내용")).id();
        ids.put(HANDOVER_POST,hand);
        ids.put(HANDOVER_COMMENT,handover.addComment(p,store,hand,() -> new BoardRequest.Comment("원문 댓글")).id());
        ids.put(ITEM,inventory.create(p,store,itemValues("원문 품목",100L)).id());
        return new Fixture(p,store,ids);
    }
    private AccountPrincipal staff(Fixture f) {
        String login=UUID.randomUUID().toString();
        jdbc.update("INSERT INTO staff(owner_id,login_id,password_hash,display_name,created_at,updated_at) VALUES (?,?,'synthetic-hash','검증 점원',UTC_TIMESTAMP(6),UTC_TIMESTAMP(6))",f.principal().accountId(),login);
        long id=jdbc.queryForObject("SELECT id FROM staff WHERE login_id=?",Long.class,login);
        jdbc.update("INSERT INTO staff_assignment(staff_id,store_id,can_view_dashboard,can_correct_receipt,created_at,updated_at) VALUES (?,?,false,false,UTC_TIMESTAMP(6),UTC_TIMESTAMP(6))",id,f.store());
        return new AccountPrincipal(id,AccountRole.STAFF,"storage-staff-test");
    }
    private static void await(CountDownLatch latch) {
        try { if(!latch.await(10,TimeUnit.SECONDS)) throw new AssertionError("경합 검증 대기 초과"); }
        catch(InterruptedException error) { Thread.currentThread().interrupt(); throw new AssertionError(error); }
    }
}
