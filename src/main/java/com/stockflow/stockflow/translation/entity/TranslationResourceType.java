package com.stockflow.stockflow.translation.entity;

/** 테이블·필드 이름은 서버 enum만 SQL에 사용하며 요청 문자열을 SQL에 결합하지 않는다. */
public enum TranslationResourceType {
    OWNER_POST("owner_post",null,null),
    OWNER_COMMENT("owner_post_comment","owner_post","owner_post_id"),
    HANDOVER_POST("handover_post",null,null),
    HANDOVER_COMMENT("handover_post_comment","handover_post","handover_post_id"),
    ITEM("item",null,null);

    private final String table;
    private final String parentTable;
    private final String parentColumn;
    TranslationResourceType(String table,String parentTable,String parentColumn) {
        this.table=table; this.parentTable=parentTable; this.parentColumn=parentColumn;
    }
    public String table() { return table; }
    public String parentTable() { return parentTable; }
    public String parentColumn() { return parentColumn; }
    public boolean ownerBoard() { return this==OWNER_POST || this==OWNER_COMMENT; }
    public boolean allows(String field) {
        return this==ITEM ? "name".equals(field) : parentTable!=null ? "content".equals(field)
                : "title".equals(field) || "content".equals(field);
    }
}
