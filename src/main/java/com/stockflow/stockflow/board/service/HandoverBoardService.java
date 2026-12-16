package com.stockflow.stockflow.board.service;

import com.stockflow.stockflow._core.error.*;
import com.stockflow.stockflow.account.entity.*;
import com.stockflow.stockflow.account.repository.*;
import com.stockflow.stockflow.account.security.*;
import com.stockflow.stockflow.account.service.StoreAuthorization;
import com.stockflow.stockflow.account.service.StoreAuthorization.Permission;
import com.stockflow.stockflow.store.repository.StoreRepository;
import com.stockflow.stockflow.board.dto.*;
import com.stockflow.stockflow.board.entity.*;
import com.stockflow.stockflow.board.repository.*;
import com.stockflow.stockflow.notification.dto.NotificationPageRequest;

import java.time.*;
import java.util.List;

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

    public HandoverBoardService(HandoverPostRepository posts, HandoverPostCommentRepository comments,
                                OwnerRepository owners, StaffRepository staff, StoreRepository stores,
                                StoreAuthorization authorization, Clock clock) {
        this.posts = posts;
        this.comments = comments;
        this.owners = owners;
        this.staff = staff;
        this.stores = stores;
        this.authorization = authorization;
        this.clock = clock;
    }

    /**
     * 점주는 모든 요청에서 읽기 소유 범위, 점원은 작업 종류별 이용권·배정을 검사한다.
     */
    public void authorize(AccountPrincipal principal, long storeId, boolean write) {
        if (principal == null) throw new BusinessException(ErrorCode.UNAUTHENTICATED);
        BoardRequest.id(storeId, "storeId");
        authorization.require(principal, storeId,
                write && principal.role() == AccountRole.STAFF ? Permission.STORE_WRITE : Permission.STORE_READ);
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public BoardResponse.Page<HandoverResponse.Summary> list(AccountPrincipal p, long storeId,
                                                             NotificationPageRequest page, BoardRequest.Search search) {
        authorize(p, storeId, false);
        long count = posts.countSearch(storeId, search.titlePattern(), search.authorName());
        long offset = BoardRequest.offset(page);
        var items = offset >= count ? List.<HandoverResponse.Summary>of()
                : posts.findPage(storeId, search.titlePattern(), search.authorName(), page.size(), offset)
                .stream().map(row -> new HandoverResponse.Summary(row.getId(),
                        name(row.getAuthorOwner(), row.getAuthorStaff()), role(row.getAuthorOwner()),
                        mine(p, row.getAuthorOwner(), row.getAuthorStaff()), row.getCreatedAt().atOffset(ZoneOffset.UTC),
                        row.getCategory(), row.getTitle())).toList();
        return new BoardResponse.Page<>(items, page.page(), page.size(), count);
    }

    public HandoverResponse.Post detail(AccountPrincipal p, long storeId, long id) {
        authorize(p, storeId, false);
        return postResponse(active(storeId, id, false), p);
    }

    @Transactional
    public HandoverResponse.Post create(AccountPrincipal p, long storeId, HandoverRequest.Post body) {
        authorize(p, storeId, true);
        return postResponse(posts.save(new HandoverPost(owner(p), member(p), stores.getReferenceById(storeId),
                body.category(), body.title(), body.content(), now())), p);
    }

    @Transactional
    public HandoverResponse.Post edit(AccountPrincipal p, long storeId, long id, HandoverRequest.Post body) {
        authorize(p, storeId, true);
        var post = active(storeId, id, true);
        own(p, post.getAuthorOwner(), post.getAuthorStaff());
        post.edit(body.category(), body.title(), body.content(), now());
        return postResponse(post, p);
    }

    @Transactional
    public void delete(AccountPrincipal p, long storeId, long id) {
        authorize(p, storeId, true);
        var post = active(storeId, id, true);
        own(p, post.getAuthorOwner(), post.getAuthorStaff());
        var time = now();
        post.delete(time);
        comments.deleteChildren(id, time);
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public BoardResponse.Page<HandoverResponse.Comment> comments(AccountPrincipal p, long storeId, long id,
                                                                 NotificationPageRequest page) {
        authorize(p, storeId, false);
        active(storeId, id, false);
        long count = comments.countByPost_IdAndDeletedAtIsNull(id);
        long offset = BoardRequest.offset(page);
        var items = offset >= count ? List.<HandoverResponse.Comment>of()
                : comments.findPage(id, page.size(), offset).stream().map(c -> commentResponse(c, p)).toList();
        return new BoardResponse.Page<>(items, page.page(), page.size(), count);
    }

    @Transactional
    public HandoverResponse.Comment addComment(AccountPrincipal p, long storeId, long id, BoardRequest.Comment body) {
        authorize(p, storeId, true);
        var parent = active(storeId, id, true);
        return commentResponse(comments.save(new HandoverPostComment(owner(p), member(p), parent, body.content(), now())), p);
    }

    @Transactional
    public HandoverResponse.Comment editComment(AccountPrincipal p, long storeId, long id, long commentId, BoardRequest.Comment body) {
        authorize(p, storeId, true);
        active(storeId, id, true);
        var comment = comment(id, commentId);
        own(p, comment.getAuthorOwner(), comment.getAuthorStaff());
        comment.edit(body.content(), now());
        return commentResponse(comment, p);
    }

    @Transactional
    public void deleteComment(AccountPrincipal p, long storeId, long id, long commentId) {
        authorize(p, storeId, true);
        active(storeId, id, true);
        var comment = comment(id, commentId);
        own(p, comment.getAuthorOwner(), comment.getAuthorStaff());
        comment.delete(now());
    }

    private HandoverPost active(long storeId, long id, boolean lock) {
        BoardRequest.id(id, "postId");
        var post = (lock ? posts.lockInStore(id, storeId) : posts.findByIdAndStore_Id(id, storeId))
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
                post.getCreatedAt().atOffset(ZoneOffset.UTC), post.getCategory(), post.getTitle(), post.getContent());
    }

    private static HandoverResponse.Comment commentResponse(HandoverPostComment comment, AccountPrincipal p) {
        return new HandoverResponse.Comment(comment.getId(), name(comment.getAuthorOwner(), comment.getAuthorStaff()),
                role(comment.getAuthorOwner()), mine(p, comment.getAuthorOwner(), comment.getAuthorStaff()),
                comment.getCreatedAt().atOffset(ZoneOffset.UTC), comment.getContent());
    }
}
