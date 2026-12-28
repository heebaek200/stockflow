package com.stockflow.stockflow.board.service;

import com.stockflow.stockflow._core.error.*;
import com.stockflow.stockflow._core.pagination.PaginationRequest;
import com.stockflow.stockflow.account.repository.OwnerRepository;
import com.stockflow.stockflow.account.security.*;
import com.stockflow.stockflow.board.dto.*;
import com.stockflow.stockflow.board.entity.*;
import com.stockflow.stockflow.board.repository.*;
import com.stockflow.stockflow.translation.service.TranslationInvalidation;
import static com.stockflow.stockflow.translation.entity.TranslationResourceType.*;
import java.util.Map;
import java.time.*;
import java.util.List;
import java.util.stream.Collectors;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 점포·이용권에 의존하지 않는 점주 게시판 처리와 부모 글 잠금을 담당한다. */
@Service
@Transactional(readOnly = true)
public class OwnerBoardService {
    private final OwnerPostRepository posts;
    private final OwnerPostCommentRepository comments;
    private final OwnerRepository owners;
    private final Clock clock;
    private final TranslationInvalidation translations;

    public OwnerBoardService(OwnerPostRepository posts, OwnerPostCommentRepository comments,
                             OwnerRepository owners, Clock clock, TranslationInvalidation translations) {
        this.posts = posts; this.comments = comments; this.owners = owners; this.clock = clock;
        this.translations=translations;
    }
    public static long requireOwner(AccountPrincipal principal) {
        if (principal == null) throw new BusinessException(ErrorCode.UNAUTHENTICATED);
        if (principal.role() != AccountRole.OWNER) throw new BusinessException(ErrorCode.ACCESS_DENIED);
        return principal.accountId();
    }
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public BoardResponse.Page<BoardResponse.Summary> list(AccountPrincipal principal,
            PaginationRequest page, BoardRequest.Search search) {
        long owner = requireOwner(principal);
        long offset = page.offset();
        long count;
        List<OwnerPostRepository.PostRow> rows;
        if (search.authorName() != null) {
            List<Long> ids = posts.findAuthorIds(search.authorName());
            if (ids.isEmpty()) return new BoardResponse.Page<>(List.of(), page.page(), page.size(), 0);
            count = posts.countByAuthors(ids);
            rows = offset >= count ? List.of() : posts.findAuthorPage(ids, page.size(), offset);
        } else if (search.title() != null) {
            String pattern = search.titlePattern();
            count = posts.countByTitle(pattern);
            rows = offset >= count ? List.of() : posts.findTitlePage(pattern, page.size(), offset);
        } else {
            count = posts.countActive();
            rows = offset >= count ? List.of() : posts.findActivePage(page.size(), offset);
        }
        if (rows.isEmpty()) return new BoardResponse.Page<>(List.of(), page.page(), page.size(), count);

        List<Long> authorIds = rows.stream().map(OwnerPostRepository.PostRow::getOwnerId).distinct().toList();
        Map<Long, String> names = posts.findAuthors(authorIds).stream().collect(Collectors.toMap(
                OwnerPostRepository.AuthorRow::getId, OwnerPostRepository.AuthorRow::getDisplayName));
        List<BoardResponse.Summary> items = rows.stream().map(p -> new BoardResponse.Summary(p.getId(), names.get(p.getOwnerId()),
                p.getOwnerId() == owner, p.getCreatedAt().atOffset(ZoneOffset.UTC), p.getCategory(), p.getTitle(),p.getTranslationSourceVersion())).toList();
        return new BoardResponse.Page<>(items, page.page(), page.size(), count);
    }
    public BoardResponse.Post detail(AccountPrincipal principal, long id) {
        long owner = requireOwner(principal);
        return postResponse(active(id, false), owner);
    }
    @Transactional
    public BoardResponse.Post create(AccountPrincipal principal, BoardRequest.Post body) {
        long owner = requireOwner(principal);
        return postResponse(posts.save(new OwnerPost(owners.getReferenceById(owner),
                body.category(), body.title(), body.content(), now())), owner);
    }
    @Transactional
    public BoardResponse.Post edit(AccountPrincipal principal, long id, BoardRequest.Post body) {
        long owner = requireOwner(principal);
        OwnerPost post = active(id, true);
        own(post.getOwner().getId(), owner);
        long version=post.getTranslationSourceVersion();
        post.edit(body.category(), body.title(), body.content(), now());
        if (post.getTranslationSourceVersion()!=version) translations.invalidate(OWNER_POST,id);
        return postResponse(post, owner);
    }
    @Transactional
    public void delete(AccountPrincipal principal, long id) {
        long owner = requireOwner(principal);
        OwnerPost post = active(id, true);
        own(post.getOwner().getId(), owner);
        LocalDateTime now = now();
        post.delete(now);
        comments.deleteChildren(id, now);
        translations.invalidatePost(OWNER_POST,id);
    }
    public BoardResponse.Page<BoardResponse.Comment> comments(AccountPrincipal principal, long id, PaginationRequest page) {
        long owner = requireOwner(principal);
        active(id, false);
        long count = comments.countByPost_IdAndDeletedAtIsNull(id);
        long offset = page.offset();
        List<BoardResponse.Comment> items = offset >= count ? List.<BoardResponse.Comment>of() : comments.findPage(id, page.size(), offset)
                .stream().map(c -> commentResponse(c, owner)).toList();
        return new BoardResponse.Page<>(items, page.page(), page.size(), count);
    }
    @Transactional
    public BoardResponse.Comment addComment(AccountPrincipal principal, long id, BoardRequest.Comment body) {
        long owner = requireOwner(principal);
        OwnerPost post = active(id, true);
        return commentResponse(comments.save(new OwnerPostComment(owners.getReferenceById(owner), post, body.content(), now())), owner);
    }
    @Transactional
    public BoardResponse.Comment editComment(AccountPrincipal principal, long id, long commentId, BoardRequest.Comment body) {
        long owner = requireOwner(principal);
        active(id, true);
        OwnerPostComment comment = comment(id, commentId);
        own(comment.getOwner().getId(), owner);
        long version=comment.getTranslationSourceVersion();
        comment.edit(body.content(), now());
        if (comment.getTranslationSourceVersion()!=version) translations.invalidate(OWNER_COMMENT,commentId);
        return commentResponse(comment, owner);
    }
    @Transactional
    public void deleteComment(AccountPrincipal principal, long id, long commentId) {
        long owner = requireOwner(principal);
        active(id, true);
        OwnerPostComment comment = comment(id, commentId);
        own(comment.getOwner().getId(), owner);
        comment.delete(now());
        translations.invalidate(OWNER_COMMENT,commentId);
    }
    private OwnerPost active(long id, boolean lock) {
        BoardRequest.id(id, "postId");
        OwnerPost post = (lock ? posts.lockById(id) : posts.findById(id))
                .orElseThrow(() -> new BusinessException(ErrorCode.RESOURCE_NOT_FOUND));
        if (post.getDeletedAt() != null) throw new BusinessException(ErrorCode.RESOURCE_NOT_FOUND);
        return post;
    }
    private OwnerPostComment comment(long postId, long id) {
        BoardRequest.id(id, "commentId");
        return comments.findByIdAndPost_IdAndDeletedAtIsNull(id, postId)
                .orElseThrow(() -> new BusinessException(ErrorCode.RESOURCE_NOT_FOUND));
    }
    private static void own(long author, long owner) {
        if (author != owner) throw new BusinessException(ErrorCode.ACCESS_DENIED);
    }
    private LocalDateTime now() { return LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC); }
    private static BoardResponse.Post postResponse(OwnerPost p, long owner) {
        return new BoardResponse.Post(p.getId(), p.getOwner().getDisplayName(), p.getOwner().getId() == owner,
                p.getCreatedAt().atOffset(ZoneOffset.UTC), p.getCategory(), p.getTitle(), p.getContent(),p.getTranslationSourceVersion());
    }
    private static BoardResponse.Comment commentResponse(OwnerPostComment c, long owner) {
        return new BoardResponse.Comment(c.getId(), c.getOwner().getDisplayName(), c.getOwner().getId() == owner,
                c.getCreatedAt().atOffset(ZoneOffset.UTC), c.getContent(),c.getTranslationSourceVersion());
    }
}

