package stage5;

import com.stockflow.stockflow.account.security.*;
import com.stockflow.stockflow.account.service.*;
import com.stockflow.stockflow.account.entity.*;
import com.stockflow.stockflow.account.repository.*;
import com.stockflow.stockflow.store.entity.Store;
import com.stockflow.stockflow.store.repository.StoreRepository;
import com.stockflow.stockflow.board.service.OwnerBoardService;
import com.stockflow.stockflow._core.config.AuthSettings;
import com.stockflow.stockflow._core.error.*;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.mock.web.*;
import org.springframework.security.core.context.SecurityContextHolder;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;
import jakarta.servlet.Filter;
import com.sun.net.httpserver.HttpServer;
import java.net.*;
import java.net.http.*;
import java.nio.file.*;
import java.time.*;
import java.util.*;
import java.util.concurrent.atomic.*;
import static org.mockito.Mockito.*;

/** 실제 JWT·Redis 세션·점포 인가를 사용하되 저장소 조회는 합성 대역이다. */
public class SecurityVerification {
    static final List<Map<String,Object>> cases = new ArrayList<>();
    static final ObjectMapper json = JsonMapper.builder().build();
    static final AtomicInteger calls = new AtomicInteger();
    static final AtomicLong time = new AtomicLong(System.currentTimeMillis());
    static void require(boolean result) { if (!result) throw new IllegalStateException("검증 실패"); }
    static void check(String name, Runnable test) {
        int before = calls.get();
        try { test.run(); cases.add(Map.of("name",name,"passed",true,"mockCalls",calls.get()-before)); }
        catch (Throwable error) { cases.add(Map.of("name",name,"passed",false,"mockCalls",calls.get()-before,"failureType",error.getClass().getSimpleName())); }
    }
    static void denied(ErrorCode code, Runnable action) {
        try { action.run(); throw new IllegalStateException("접근이 차단되지 않음"); }
        catch (BusinessException e) { require(e.code() == code); }
    }
    static class Resource {
        final String kind; final long store; final boolean approved; boolean deleted, parentDeleted;
        Resource(String kind,long store,boolean deleted,boolean parentDeleted,boolean approved) {
            this.kind=kind;this.store=store;this.deleted=deleted;this.parentDeleted=parentDeleted;this.approved=approved;
        }
    }
    static class Gate {
        final StoreAuthorization auth; final LoginSessions sessions; final String provider;
        final Map<String,String> cache = new HashMap<>();
        Gate(StoreAuthorization auth, LoginSessions sessions, String provider) { this.auth=auth;this.sessions=sessions;this.provider=provider; }
        void allow(AccountPrincipal p, Resource r) {
            if (!sessions.isActive(p,false)) throw new BusinessException(ErrorCode.UNAUTHENTICATED);
            if (r.kind.equals("owner")) OwnerBoardService.requireOwner(p);
            else auth.require(p,r.store,StoreAuthorization.Permission.STORE_READ);
            if (r.deleted || r.parentDeleted) throw new BusinessException(ErrorCode.RESOURCE_NOT_FOUND);
        }
        String read(AccountPrincipal p, Resource r, String operation) {
            allow(p,r); return cache.getOrDefault(r.kind+":"+r.store,"PENDING");
        }
        String request(AccountPrincipal p, Resource r, String field, Runnable beforeSave) {
            allow(p,r);
            if (!r.approved || !Set.of("title","content","name").contains(field)) throw new BusinessException(ErrorCode.ACCESS_DENIED);
            try {
                HttpResponse<String> response = HttpClient.newHttpClient().send(HttpRequest.newBuilder(URI.create(provider)).POST(HttpRequest.BodyPublishers.ofString("{\"synthetic\":\"stage5-fixed-fixture\"}")).build(),HttpResponse.BodyHandlers.ofString());
                beforeSave.run(); allow(p,r); cache.put(r.kind+":"+r.store,response.body()); return response.body();
            } catch (BusinessException e) { throw e; } catch (Exception e) { throw new IllegalStateException("로컬 모의 전송 실패"); }
        }
    }
    public static void main(String[] args) throws Exception {
        Files.createDirectories(Path.of("evidence"));
        LettuceConnectionFactory connection = new LettuceConnectionFactory("127.0.0.1",6415); connection.afterPropertiesSet(); connection.start();
        StringRedisTemplate redis = new StringRedisTemplate(connection);
        Clock clock = new Clock() { public ZoneId getZone(){return ZoneOffset.UTC;} public Clock withZone(ZoneId zone){return this;} public Instant instant(){return Instant.ofEpochMilli(time.get());} };
        StaffAuthentication staffAuth=mock(StaffAuthentication.class); when(staffAuth.currentVersion(2L)).thenReturn(0L);
        LoginSessions sessions = new LoginSessions(redis,clock,staffAuth);
        AccountPrincipal owner=sessions.start(1,AccountRole.OWNER).principal(), staff=sessions.start(2,AccountRole.STAFF).principal();
        Owner ownerEntity=mock(Owner.class); when(ownerEntity.getId()).thenReturn(1L);
        Store store=mock(Store.class);when(store.getId()).thenReturn(10L);when(store.getOwner()).thenReturn(ownerEntity);
        Store other=mock(Store.class);when(other.getId()).thenReturn(20L);when(other.getOwner()).thenReturn(ownerEntity);
        Staff member=mock(Staff.class);when(member.getOwner()).thenReturn(ownerEntity);
        StaffAssignment assignment=mock(StaffAssignment.class);when(assignment.getStore()).thenReturn(store);when(assignment.getStaff()).thenReturn(member);
        StoreRepository stores=mock(StoreRepository.class);when(stores.findById(10L)).thenReturn(Optional.of(store));when(stores.findById(20L)).thenReturn(Optional.of(other));
        StaffAssignmentRepository assignments=mock(StaffAssignmentRepository.class);when(assignments.findCurrentByStaffId(2L)).thenReturn(Optional.of(assignment));
        StaffEntitlementAccess entitlement=mock(StaffEntitlementAccess.class);DefaultListableBeanFactory beans=new DefaultListableBeanFactory();beans.registerSingleton("access",entitlement);
        StoreAuthorization authorization=new StoreAuthorization(stores,assignments,beans.getBeanProvider(StaffEntitlementAccess.class));
        HttpServer provider=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        provider.createContext("/",exchange->{exchange.getRequestBody().readAllBytes();calls.incrementAndGet();byte[] body="MOCK_RESULT_STAGE5".getBytes();exchange.sendResponseHeaders(200,body.length);exchange.getResponseBody().write(body);exchange.close();});provider.start();
        Gate gate=new Gate(authorization,sessions,"http://127.0.0.1:"+provider.getAddress().getPort());
        Resource board=new Resource("owner",10,false,false,true), handover=new Resource("handover",10,false,false,true);
        try {
            check("실제 AccessTokens의 발급·검증과 Redis 세션 연계",()->{
                byte[] bytes=new byte[32];new java.security.SecureRandom().nextBytes(bytes);String key=Base64.getEncoder().encodeToString(bytes);
                AuthSettings settings=new AuthSettings(URI.create("http://127.0.0.1"),key,"",key,"",Duration.ofHours(12));
                MockEnvironment env=new MockEnvironment();env.setActiveProfiles("local");AccessTokens tokens=new AccessTokens(settings,clock,env);
                String token=tokens.issue(owner).accessToken();require(tokens.parse(token).equals(owner));
            });
            for(String operation:List.of("request","result","completion","cache")) check("점원 점주 게시판 차단 / "+operation,()->denied(ErrorCode.ACCESS_DENIED,()->gate.read(staff,board,operation)));
            for(String operation:List.of("request","result","completion","cache")) check("타 점포 인수인계 차단 / "+operation,()->denied(ErrorCode.RESOURCE_NOT_FOUND,()->gate.read(staff,new Resource("handover",20,false,false,true),operation)));
            check("허용 원본의 요청·조회·완료·캐시 재사용",()->{gate.request(staff,handover,"content",()->{});for(String op:List.of("result","completion","cache"))require(gate.read(staff,handover,op).equals("MOCK_RESULT_STAGE5"));});
            check("배정 회수 후 기존 캐시 및 지연 결과 저장 차단",()->{
                gate.cache.clear();
                denied(ErrorCode.ACCESS_DENIED,()->gate.request(staff,handover,"content",()->when(assignments.findCurrentByStaffId(2L)).thenReturn(Optional.empty())));
                for(String op:List.of("result","completion","cache"))denied(ErrorCode.ACCESS_DENIED,()->gate.read(staff,handover,op));
                require(gate.cache.isEmpty());
                when(assignments.findCurrentByStaffId(2L)).thenReturn(Optional.of(assignment));
                gate.request(staff,handover,"content",()->{});
            });
            check("점원 이용권 만료의 기존 STORE_READ 오류 유지",()->{
                doThrow(new BusinessException(ErrorCode.ENTITLEMENT_REQUIRED)).when(entitlement).requireActive(1L);
                for(String op:List.of("request","result","completion","cache"))denied(ErrorCode.ACCESS_DENIED,()->gate.read(staff,handover,op));
                require(gate.read(owner,handover,"result").equals("MOCK_RESULT_STAGE5"));reset(entitlement);
            });
            check("삭제 글·댓글·부모 삭제의 조회 및 저장 차단",()->{
                for(Resource r:List.of(new Resource("handover",10,true,false,true),new Resource("handover",10,false,true,true))) {
                    denied(ErrorCode.RESOURCE_NOT_FOUND,()->gate.read(staff,r,"cache"));denied(ErrorCode.RESOURCE_NOT_FOUND,()->gate.request(staff,r,"content",()->{}));
                }
            });
            check("모의 응답 도착 전 글·댓글 삭제 시 저장 직전 재검사로 폐기",()->{
                gate.cache.clear();
                Resource changing=new Resource("handover",10,false,false,true);
                denied(ErrorCode.RESOURCE_NOT_FOUND,()->gate.request(staff,changing,"content",()->changing.deleted=true));
                require(gate.cache.isEmpty());
                Resource parent=new Resource("handover",10,false,false,true);
                denied(ErrorCode.RESOURCE_NOT_FOUND,()->gate.request(staff,parent,"content",()->parent.parentDeleted=true));
                require(gate.cache.isEmpty());
            });
            check("미승인 자료·제외 필드의 외부 전송 차단",()->{
                denied(ErrorCode.ACCESS_DENIED,()->gate.request(owner,new Resource("owner",10,false,false,false),"content",()->{}));
                for(String field:List.of("contact","supplierName","memo","aiExplanation","displayName","storeName"))denied(ErrorCode.ACCESS_DENIED,()->gate.request(owner,board,field,()->{}));
            });
            check("점원 계정 삭제·인증 버전 변경 뒤 캐시 접근 차단",()->{
                when(staffAuth.currentVersion(2L)).thenReturn(1L);denied(ErrorCode.UNAUTHENTICATED,()->gate.read(staff,handover,"cache"));when(staffAuth.currentVersion(2L)).thenReturn(0L);
            });
            check("로그인 세션 기본 TTL은 3시간",()->require(redis.getExpire("stockflow:login:"+owner.sessionId())>=10795));
            check("자동 요청·완료 조회 처리안은 활동 시각과 TTL을 늘리지 않음",()->{
                String k="stockflow:login:"+owner.sessionId();String activity=(String)redis.opsForHash().get(k,"activity");redis.expire(k,Duration.ofSeconds(30));
                time.addAndGet(1000);gate.request(owner,board,"title",()->{});for(String op:List.of("result","completion","cache"))gate.read(owner,board,op);
                require(redis.opsForHash().get(k,"activity").equals(activity));require(redis.getExpire(k)<=30);
            });
            check("현재 실제 AccessFilter는 번역 자동 경로도 활동으로 취급하는 미충족 확인",()->{
                try {
                    byte[] bytes=new byte[32];new java.security.SecureRandom().nextBytes(bytes);String key=Base64.getEncoder().encodeToString(bytes);
                    AuthSettings settings=new AuthSettings(URI.create("http://127.0.0.1"),key,"",key,"",Duration.ofHours(12));MockEnvironment env=new MockEnvironment();env.setActiveProfiles("local");AccessTokens tokens=new AccessTokens(settings,clock,env);
                    Class<?> type=Class.forName("com.stockflow.stockflow._core.config.SecurityConfiguration$AccessFilter");var ctor=type.getDeclaredConstructor(AccessTokens.class,LoginSessions.class,ObjectMapper.class);ctor.setAccessible(true);Filter filter=(Filter)ctor.newInstance(tokens,sessions,json);
                    for(String method:List.of("POST","GET")) {
                        String k="stockflow:login:"+owner.sessionId();redis.expire(k,Duration.ofSeconds(30));time.addAndGet(1000);
                        MockHttpServletRequest req=new MockHttpServletRequest(method,"/api/translations/status");req.addHeader("Authorization","Bearer "+tokens.issue(owner).accessToken());
                        filter.doFilter(req,new MockHttpServletResponse(),(request,response)->{});require(redis.getExpire(k)>=10795);SecurityContextHolder.clearContext();
                    }
                }catch(Exception e){throw new IllegalStateException("실제 필터 검증 실패");}
            });
            check("비활동 검사 후 실제 Redis TTL 만료 시 기존 토큰 세션 거절",()->{
                try {String k="stockflow:login:"+owner.sessionId();redis.expire(k,Duration.ofSeconds(1));require(sessions.isActive(owner,false));Thread.sleep(1200);require(!sessions.isActive(owner,false));}catch(InterruptedException e){throw new IllegalStateException();}
            });
        } finally { provider.stop(0);connection.destroy(); }
        long failed=cases.stream().filter(c->!(boolean)c.get("passed")).count();
        Files.writeString(Path.of("evidence/results.json"),json.writerWithDefaultPrettyPrinter().writeValueAsString(Map.of("cases",cases,"passed",cases.size()-failed,"failed",failed,"mockProviderCalls",calls.get(),"geminiCalls",0,"productionFilterMeetsAutomaticTranslationIdlePolicy",false)));
        System.out.println("5단계 검증 통과="+(cases.size()-failed)+", 실패="+failed+", 실제 필터 자동 번역 비활동 정책=미충족");if(failed>0)System.exit(1);
    }
}
