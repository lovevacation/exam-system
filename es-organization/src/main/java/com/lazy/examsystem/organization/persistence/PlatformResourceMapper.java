package com.lazy.examsystem.organization.persistence;

import java.util.List;
import org.apache.ibatis.annotations.*;

/** 保存平台资料和附件，并按发布状态提供读取投影。 */
@Mapper
public interface PlatformResourceMapper {
  record Resource(
      String id, String title, String description, boolean published, String fileName) {}

  record File(String fileName, byte[] fileData) {}

  @Select(
      """
      SELECT id,title,description,published,file_name FROM platform_resource
      WHERE id > #{after} AND (published = TRUE OR #{publishedOnly} = FALSE)
      ORDER BY id LIMIT #{limit}
      """)
  List<Resource> list(boolean publishedOnly, String after, int limit);

  @Select(
      """
      SELECT id,title,description,published,file_name FROM platform_resource
      WHERE id = #{id} AND published = TRUE
      """)
  Resource published(String id);

  @Select(
      """
      SELECT file_name,file_data FROM platform_resource
      WHERE id = #{id} AND published = TRUE AND file_data IS NOT NULL
      """)
  File publishedFile(String id);

  @Insert(
      """
      INSERT INTO platform_resource(id,title,description,published,file_name,file_data,created_by)
      VALUES(#{id},#{title},#{description},FALSE,#{fileName},#{fileData},#{actor})
      """)
  void insert(
      String id, String title, String description, String fileName, byte[] fileData, String actor);

  @Update("UPDATE platform_resource SET published = #{published} WHERE id = #{id}")
  int setPublished(String id, boolean published);
}
