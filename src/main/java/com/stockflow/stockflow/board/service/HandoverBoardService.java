package com.stockflow.stockflow.board.service;

import com.stockflow.stockflow._core.error.*;
import com.stockflow.stockflow._core.pagination.PaginationRequest;
import com.stockflow.stockflow.account.entity.*;
import com.stockflow.stockflow.account.repository.*;
import com.stockflow.stockflow.account.security.*;
import com.stockflow.stockflow.account.service.StoreAuthorization;
import com.stockflow.stockflow.account.service.StoreAuthorization.Permission;
import com.stockflow.stockflow.store.repository.StoreRepository;
import com.stockflow.stockflow.board.dto.*;
import com.stockflow.stockflow.board.entity.*;
import com.stockflow.stockflow.board.repository.*;
import com.stockflow.stockflow.translation.service.TranslationInvalidation;
import static com.stockflow.stockflow.translation.entity.TranslationResourceType.*;

import java.time.*;
import java.util.List;
import java.util.function.Supplier;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;

/**
 * 최신 점포 인가와 역할별 작성자 검사, 부모 잠금 및 논리 삭제를 수행한다.
 */
@Service
@Transactional(readOnly = true)
public class HandoverBoardService {
    private final HandoverPostRepository posts;
    private final HandoverPostCommentRepository comments;
    private final OwnerRepository owners;
    private final StaffRepository staff;
    private final StoreRepository stores;
    private final StoreAuthorization authorization;
    private final Clock clock;
    private final TranslationInvalidation translations;

    public HandoverBoardService(HandoverPostRepository posts, HandoverPostCommentRepository comments,
                                OwnerRepository owners, StaffRepository staff, StoreRepository stores,
                                StoreAuthorization authorization, Clock clock, TranslationInvalidation translations) {
        this.posts = posts;
        this.comments = comments;
        this.owners = owners;
        this.staff = staff;
        this.stores = stores;
        this.authorization = authorization;
        this.clock = clock;
        this.translations=translations;
    }

    /**
     * 업무 서비스에서 요청당 한 번 최신 권한을 확인한다. 점주는 읽기 소유 범위, 점원은 작업 종류별 이용권·배정을 검사한다.
     * 입력 Supplier는 이 검사 이후 평가하여 권한 오류가 필드 검증보다 우선하는 기존 순서를 유지한다.
     */
    private void authorize(AccountPrincipal principal, long storeId, boolean write) {
        if (principal == null) throw new BusinessException(ErrorCode.UNAUTHENTICATED);
        BoardRequest.id(storeId, "storeId");
        authorization.require(principal, storeId,
                write && principal.role() == AccountRole.STAFF ? Permission.STORE_WRITE : Permission.STORE_READ);
    }

    /** 점포별 검색과 건수를 같은 반복 읽기 트랜잭션에서 조회한다. 인가 후 검색·페이지 입력을 검증하며 요약 Projection만 읽는다. */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public BoardResponse.Page<HandoverResponse.Summary> list(AccountPrincipal p, long storeId,
                                                             Supplier<PaginationRequest> pageInput, Supplier<BoardRequest.Search> searchInput) {
        authorize(p, storeId, false);
        BoardRequest.Search search = searchInput.get();
        PaginationRequest page = pageInput.get();
        long count = posts.countSearch(storeId, search.titlePattern(), search.authorName());
        long offset = page.offset();
        List<HandoverResponse.Summary> items = offset >= count ? List.<HandoverResponse.Summary>of()
                : posts.findPage(storeId, search.titlePattern(), search.authorName(), page.size(), offset)
                .stream().map(row -> new HandoverResponse.Summary(row.getId(),
                        row.getAuthorName(), row.getAuthorOwnerId() != null ? AccountRole.OWNER : AccountRole.STAFF,
                        row.getAuthorOwnerId() != null
                            ? p.role() == AccountRole.OWNER && p.accountId() == row.getAuthorOwnerId()
                            : p.role() == AccountRole.STAFF && p.accountId() == row.getAuthorStaffId(),
                        LocalDateTime.parse(row.getCreatedAtText().replace(' ', 'T')).atOffset(ZoneOffset.UTC),
                        row.getCategory(), row.getTitle(),row.getTranslationSourceVersion())).toList();
        return new BoardResponse.Page<>(items, page.page(), page.size(), count);
    }

    public HandoverResponse.Post detail(AccountPrincipal p, long storeId, long id) {
        authorize(p, storeId, false);
        return postResponse(active(storeId, id, false), p);
    }

    /** 인가 성공 후 입력을 검사하고 한 역할의 작성자로 점포 내 글을 등록한다. */
    @Transactional
    public HandoverResponse.Post create(AccountPrincipal p, long storeId, Supplier<HandoverRequest.Post> input) {
        authorize(p, storeId, true);
        HandoverRequest.Post body = input.get();
        return postResponse(posts.save(new HandoverPost(owner(p), member(p), stores.getReferenceById(storeId),
                body.category(), body.title(), body.content(), now())), p);
    }

    /** 인가·입력 검사 후 부모 글을 잠그고 작성자 역할·ID를 검사해 같은 트랜잭션에서 수정한다. */
    @Transactional
    public HandoverResponse.Post edit(AccountPrincipal p, long storeId, long id, Supplier<HandoverRequest.Post> input) {
        authorize(p, storeId, true);
        HandoverRequest.Post body = input.get();
        HandoverPost post = active(storeId, id, true);
        own(p, post.getAuthorOwner(), post.getAuthorStaff());
        long version=post.getTranslationSourceVersion();
        post.edit(body.category(), body.title(), body.content(), now());
        if (post.getTranslationSourceVersion()!=version) translations.invalidate(HANDOVER_POST,id);
        return postResponse(post, p);
    }

    /** 글을 잠가 댓글 변경과 직렬화하고 같은 트랜잭션에서 글과 미삭제 하위 댓글을 동일 시각에 논리 삭제한다. */
    @Transactional
    public void delete(AccountPrincipal p, long storeId, long id) {
        authorize(p, storeId, true);
        HandoverPost post = active(storeId, id, true);
        own(p, post.getAuthorOwner(), post.getAuthorStaff());
        LocalDateTime time = now();
        post.delete(time);
        comments.deleteChildren(id, time);
        translations.invalidatePost(HANDOVER_POST,id);
    }

    /** 인가 후 페이지를 검사하고 점포 내 부모 글을 확인한다. 같은 트랜잭션에서 건수와 작성자를 포함한 댓글 페이지를 조회한다. */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public BoardResponse.Page<HandoverResponse.Comment> comments(AccountPrincipal p, long storeId, long id,
                                                                 Supplier<PaginationRequest> pageInput) {
        authorize(p, storeId, false);
        PaginationRequest page = pageInput.get();
        active(storeId, id, false);
        long count = comments.countByPost_IdAndDeletedAtIsNull(id);
        long offset = page.offset();
        List<HandoverResponse.Comment> items = offset >= count ? List.<HandoverResponse.Comment>of()
                : comments.findPage(id, page.toPageRequest()).stream().map(c -> commentResponse(c, p)).toList();
        return new BoardResponse.Page<>(items, page.page(), page.size(), count);
    }

    /** 인가·입력 검사 후 부모 글을 잠근다. 글 삭제와 댓글 등록을 같은 부모 잠금으로 직렬화하고 트랜잭션 안에서 댓글을 저장한다. */
    @Transactional
    public HandoverResponse.Comment addComment(AccountPrincipal p, long storeId, long id, Supplier<BoardRequest.Comment> input) {
        authorize(p, storeId, true);
        BoardRequest.Comment body = input.get();
        HandoverPost parent = active(storeId, id, true);
        return commentResponse(comments.save(new HandoverPostComment(owner(p), member(p), parent, body.content(), now())), p);
    }

    /** 인가·입력 검사 후 부모 글을 잠가 삭제 여부와 댓글 부모 관계를 확인하고 작성자 역할·ID를 검사해 수정한다. */
    @Transactional
    public HandoverResponse.Comment editComment(AccountPrincipal p, long storeId, long id, long commentId, Supplier<BoardRequest.Comment> input) {
        authorize(p, storeId, true);
        BoardRequest.Comment body = input.get();
        active(storeId, id, true);
        HandoverPostComment comment = comment(id, commentId);
        own(p, comment.getAuthorOwner(), comment.getAuthorStaff());
        long version=comment.getTranslationSourceVersion();
        comment.edit(body.content(), now());
        if (comment.getTranslationSourceVersion()!=version) translations.invalidate(HANDOVER_COMMENT,commentId);
        return commentResponse(comment, p);
    }

    /** 부모 글을 잠가 삭제와 직렬화한 뒤 작성자 권한을 검사한다. 같은 트랜잭션에서 부모 글은 유지하고 해당 댓글만 논리 삭제한다. */
    @Transactional
    public void deleteComment(AccountPrincipal p, long storeId, long id, long commentId) {
        authorize(p, storeId, true);
        active(storeId, id, true);
        HandoverPostComment comment = comment(id, commentId);
        own(p, comment.getAuthorOwner(), comment.getAuthorStaff());
        comment.delete(now());
        translations.invalidate(HANDOVER_COMMENT,commentId);
    }

    private HandoverPost active(long storeId, long id, boolean lock) {
        BoardRequest.id(id, "postId");
        HandoverPost post = (lock ? posts.lockInStore(id, storeId) : posts.findByIdAndStore_Id(id, storeId))
                .orElseThrow(() -> new BusinessException(ErrorCode.RESOURCE_NOT_FOUND));
        if (post.getDeletedAt() != null) throw new BusinessException(ErrorCode.RESOURCE_NOT_FOUND);
        return post;
    }

    private HandoverPostComment comment(long postId, long id) {
        BoardRequest.id(id, "commentId");
        return comments.findByIdAndPost_IdAndDeletedAtIsNull(id, postId)
                .orElseThrow(() -> new BusinessException(ErrorCode.RESOURCE_NOT_FOUND));
    }

    private Owner owner(AccountPrincipal p) {
        return p.role() == AccountRole.OWNER ? owners.getReferenceById(p.accountId()) : null;
    }

    private Staff member(AccountPrincipal p) {
        return p.role() == AccountRole.STAFF ? staff.getReferenceById(p.accountId()) : null;
    }

    private static boolean mine(AccountPrincipal p, Owner owner, Staff staff) {
        return owner != null ? p.role() == AccountRole.OWNER && p.accountId() == owner.getId()
                : p.role() == AccountRole.STAFF && p.accountId() == staff.getId();
    }

    private static void own(AccountPrincipal p, Owner owner, Staff staff) {
        if (!mine(p, owner, staff)) throw new BusinessException(ErrorCode.ACCESS_DENIED);
    }

    private static AccountRole role(Owner owner) {
        return owner != null ? AccountRole.OWNER : AccountRole.STAFF;
    }

    private static String name(Owner owner, Staff staff) {
        return owner != null ? owner.getDisplayName() : staff.getDeletedAt() != null ? "삭제된 점원" : staff.getDisplayName();
    }

    private LocalDateTime now() {
        return LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC);
    }

    private static HandoverResponse.Post postResponse(HandoverPost post, AccountPrincipal p) {
        return new HandoverResponse.Post(post.getId(), name(post.getAuthorOwner(), post.getAuthorStaff()),
                role(post.getAuthorOwner()), mine(p, post.getAuthorOwner(), post.getAuthorStaff()),
                post.getCreatedAt().atOffset(ZoneOffset.UTC), post.getCategory(), post.getTitle(), post.getContent(),post.getTranslationSourceVersion());
    }

    private static HandoverResponse.Comment commentResponse(HandoverPostComment comment, AccountPrincipal p) {
        return new HandoverResponse.Comment(comment.getId(), name(comment.getAuthorOwner(), comment.getAuthorStaff()),
                role(comment.getAuthorOwner()), mine(p, comment.getAuthorOwner(), comment.getAuthorStaff()),
                comment.getCreatedAt().atOffset(ZoneOffset.UTC), comment.getContent(),comment.getTranslationSourceVersion());
    }
}
