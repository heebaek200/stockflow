package com.stockflow.stockflow.board.entity;

import com.stockflow.stockflow.account.entity.Owner;
import jakarta.persistence.*;
import java.time.LocalDateTime;
import lombok.*;

/** 점주 게시판의 글 원문과 논리 삭제 상태를 보관한다. */
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Entity
@Table(name = "owner_post", indexes = {
        @Index(name = "fk_owner_post_owner_id", columnList = "owner_id"),
        @Index(name = "brd1", columnList = "deleted_at, created_at, id"),
        @Index(name = "brd2", columnList = "owner_id, deleted_at, created_at, id"),
        @Index(name = "brd3", columnList = "deleted_at, title")
})
public class OwnerPost {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @ManyToOne(fetch = FetchType.LAZY) @JoinColumn(name = "owner_id", nullable = false)
    private Owner owner;
    @Column(nullable = false, length = 32, columnDefinition = "VARCHAR(32) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_bin")
    private String category;
    @Column(nullable = false, length = 100)
    private String title;
    @Column(nullable = false, length = 5000)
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

    public OwnerPost(Owner owner, String category, String title, String content, LocalDateTime now) {
        this.owner = owner;
        this.category = category;
        this.title = title;
        this.content = content;
        this.createdAt = now;
        this.updatedAt = now;
    }

    public void edit(String category, String title, String content, LocalDateTime now) {
        if (!java.util.Objects.equals(this.title,title) || !java.util.Objects.equals(this.content,content)) {
            translationSourceVersion = Math.incrementExact(translationSourceVersion);
        }
        this.category = category;
        this.title = title;
        this.content = content;
        this.updatedAt = now;
    }

    public void delete(LocalDateTime now) {
        this.deletedAt = now;
    }
}

