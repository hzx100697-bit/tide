package com.tide.module.ai.kb;

import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.List;
import java.util.Map;

/**
 * 知识库 Mapper（FR-34 检索 / FR-46 维护）。
 *
 * <p>放在独立文件而不是写成内部接口：MyBatis 按类名注册 Mapper，
 * 内部类的全限定名带 {@code $}，部分扫描实现会漏掉它。
 * 一个独立文件换来的是「不用赌框架行为」。
 */
@Mapper
public interface KnowledgeMapper {

    @Select("""
            SELECT c.id, c.base_id, b.title, c.chunk_no, c.content
            FROM knowledge_chunk c JOIN knowledge_base b ON b.id = c.base_id
            WHERE b.enabled = 1 AND b.deleted = 0
            """)
    List<KnowledgeService.Chunk> allChunks();

    @Select("""
            SELECT id, title, category, chunk_count, enabled, created_at
            FROM knowledge_base WHERE deleted = 0 ORDER BY id
            """)
    List<Map<String, Object>> listBases();

    @org.apache.ibatis.annotations.Insert("""
            INSERT INTO knowledge_base (title, category, chunk_count, enabled, created_at)
            VALUES (#{title}, #{category}, 0, 1, NOW(3))
            """)
    int insertBase(@Param("title") String title, @Param("category") String category);

    @Select("SELECT LAST_INSERT_ID()")
    Long lastInsertId();

    @org.apache.ibatis.annotations.Update("""
            UPDATE knowledge_base SET title = #{title}, category = #{category}, enabled = #{enabled}
            WHERE id = #{id} AND deleted = 0
            """)
    int updateBase(@Param("id") Long id, @Param("title") String title,
                   @Param("category") String category, @Param("enabled") int enabled);

    @org.apache.ibatis.annotations.Update("""
            UPDATE knowledge_base SET deleted = 1 WHERE id = #{id}
            """)
    int softDeleteBase(@Param("id") Long id);

    @Select("""
            SELECT id, base_id, chunk_no, content FROM knowledge_chunk
            WHERE base_id = #{baseId} ORDER BY chunk_no
            """)
    List<Map<String, Object>> listChunks(@Param("baseId") Long baseId);

    @Select("SELECT COALESCE(MAX(chunk_no), 0) FROM knowledge_chunk WHERE base_id = #{baseId}")
    int maxChunkNo(@Param("baseId") Long baseId);

    @org.apache.ibatis.annotations.Insert("""
            INSERT INTO knowledge_chunk (base_id, chunk_no, content, created_at)
            VALUES (#{baseId}, #{no}, #{content}, NOW(3))
            """)
    int insertChunk(@Param("baseId") Long baseId, @Param("no") int no,
                    @Param("content") String content);

    @org.apache.ibatis.annotations.Delete("""
            DELETE FROM knowledge_chunk WHERE id = #{id}
            """)
    int deleteChunk(@Param("id") Long id);

    @org.apache.ibatis.annotations.Update("""
            UPDATE knowledge_base
            SET chunk_count = (SELECT COUNT(*) FROM knowledge_chunk WHERE base_id = #{baseId})
            WHERE id = #{baseId}
            """)
    int refreshChunkCount(@Param("baseId") Long baseId);
}
