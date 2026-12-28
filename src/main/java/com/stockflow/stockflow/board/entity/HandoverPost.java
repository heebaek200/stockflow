package com.stockflow.stockflow.board.entity;

import com.stockflow.stockflow.account.entity.*;
import com.stockflow.stockflow.store.entity.Store;
import jakarta.persistence.*;

import java.time.LocalDateTime;

import lombok.*;

/**
 * 작성자 FK와 원문을 보존하며 논리 삭제하는 인수인계 글이다.
 */
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Entity
@Table(name = "handover_post")
public class HandoverPost {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "store_id", nullable = false)
    private Store store;
    @Column(nullable = false, length = 32, columnDefinition = "VARCHAR(32) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_bin")
    private String category;
    @Column(nullable = false, length = 100)
    private String title;
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "author_owner_id")
    private Owner authorOwner;
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "author_staff_id")
    private Staff authorStaff;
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

    /**
     * 한 역할의 작성자를 지정해 새 원문을 생성한다.
     */
    public HandoverPost(Owner owner, Staff staff, Store store, String category, String title, String content, LocalDateTime now) {
        if ((owner == null) == (staff == null)) throw new IllegalArgumentException("작성자는 한 역할만 지정해야 합니다.");
        this.authorOwner = owner;
        this.authorStaff = staff;
        this.store = store;
        this.category = category;
        this.title = title;
        this.content = content;
        this.createdAt = now;
        this.updatedAt = now;
    }

    /**
     * 작성자와 생성 시각을 유지하며 내용을 수정한다.
     */
    public void edit(String category, String title, String content, LocalDateTime now) {
        if (!java.util.Objects.equals(this.title,title) || !java.util.Objects.equals(this.content,content)) {
            translationSourceVersion = Math.incrementExact(translationSourceVersion);
        }
        this.category = category;
        this.title = title;
        this.content = content;
        this.updatedAt = now;
    }

    /**
     * 원문을 보존하고 삭제 시각만 기록한다.
     */
    public void delete(LocalDateTime now) {
        this.deletedAt = now;
    }
}
