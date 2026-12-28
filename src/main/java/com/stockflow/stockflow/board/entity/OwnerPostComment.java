package com.stockflow.stockflow.board.entity;

import com.stockflow.stockflow.account.entity.Owner;
import jakarta.persistence.*;
import java.time.LocalDateTime;
import lombok.*;

/** 점주 게시판의 댓글 원문과 논리 삭제 상태를 보관한다. */
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Entity
@Table(name = "owner_post_comment")
public class OwnerPostComment {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @ManyToOne(fetch = FetchType.LAZY) @JoinColumn(name = "owner_id", nullable = false)
    private Owner owner;
    @ManyToOne(fetch = FetchType.LAZY) @JoinColumn(name = "owner_post_id", nullable = false)
    private OwnerPost post;
    @Column(nullable = false, length = 500)
    private String content;
    @org.hibernate.annotations.ColumnDefault("1")
    @Column(name = "translation_source_version", nullable = false)
    private long translationSourceVersion = 1;
    @Column(nullable = false, columnDefinition = "DATETIME(6)")
    private LocalDateTime createdAt;
    @Column(nullable = false, columnDefinition = "DATETIME(6)")
    private LocalDateTime updatedAt;
    @Column(columnDefinition = "DATETIME(6)")
    private LocalDateTime deletedAt;

    public OwnerPostComment(Owner owner, OwnerPost post, String content, LocalDateTime now) {
        this.owner = owner;
        this.post = post;
        this.content = content;
        this.createdAt = now;
        this.updatedAt = now;
    }

    public void edit(String content, LocalDateTime now) {
        if (!java.util.Objects.equals(this.content,content)) {
            translationSourceVersion = Math.incrementExact(translationSourceVersion);
        }
        this.content = content;
        this.updatedAt = now;
    }

    public void delete(LocalDateTime now) {
        this.deletedAt = now;
    }
}

