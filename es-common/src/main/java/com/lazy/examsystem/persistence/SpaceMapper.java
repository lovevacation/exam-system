package com.lazy.examsystem.persistence;

import com.lazy.examsystem.persistence.SpaceRows.*;
import java.util.List;
import org.apache.ibatis.annotations.*;

/** 读写空间、资源引用和访问授权。 */
@Mapper
public interface SpaceMapper {
  @Select("SELECT * FROM space WHERE org_id=#{org} AND id=#{id}")
  Space space(String org, String id);

  @Select("SELECT * FROM space WHERE org_id=#{org} AND id>#{after} ORDER BY id LIMIT #{limit}")
  List<Space> page(String org, String after, int limit);

  @Select(
      "SELECT COUNT(*) FROM space WHERE org_id=#{org} AND status<>'DELETED' AND"
          + " LOWER(name)=LOWER(#{name})")
  int existsByName(String org, String name);

  @Update(
      "UPDATE space SET"
          + " name=#{name},description=#{description},status=#{status},public_read=#{publicRead},revision=revision+1"
          + " WHERE org_id=#{orgId} AND id=#{id} AND revision=#{revision}")
  int update(Space space);

  @Select(
      "SELECT * FROM space_directory WHERE org_id=#{org} AND space_id=#{space} ORDER BY id LIMIT"
          + " #{limit} OFFSET #{offset}")
  List<Directory> directories(String org, String space, int limit, int offset);

  @Select("SELECT * FROM space_directory WHERE org_id=#{org} AND space_id=#{space} AND id=#{id}")
  Directory directory(String org, String space, String id);

  @Insert(
      "INSERT INTO space_directory(id,org_id,space_id,parent_id,name)"
          + " VALUES(#{id},#{orgId},#{spaceId},#{parentId},#{name})")
  void insertDirectory(Directory d);

  @Update(
      "UPDATE space_directory SET name=#{name},revision=revision+1 WHERE org_id=#{orgId} AND"
          + " space_id=#{spaceId} AND id=#{id} AND revision=#{revision}")
  int rename(Directory d);

  @Select(
      "SELECT COUNT(*) FROM space_directory WHERE org_id=#{org} AND space_id=#{space} AND"
          + " parent_id=#{id}")
  int childCount(String org, String space, String id);

  @Delete("DELETE FROM space_directory WHERE org_id=#{org} AND space_id=#{space} AND id=#{id}")
  void deleteDirectory(String org, String space, String id);

  @Select("SELECT * FROM resource_ref WHERE org_id=#{org} AND id=#{id}")
  Ref ref(String org, String id);

  @Select("SELECT * FROM resource WHERE org_id=#{org} AND id=#{id}")
  Resource resource(String org, String id);

  @Select(
      """
<script>
SELECT f.id,f.directory_id,f.resource_id,r.type,
    COALESCE(qv.title,p.title,CASE WHEN c.id IS NOT NULL THEN CONCAT(e.title,' · ',c.member_name) END) AS title
FROM resource_ref f JOIN resource r ON r.org_id=f.org_id AND r.id=f.resource_id
LEFT JOIN question q ON r.type='QUESTION' AND q.org_id=r.org_id AND q.id=r.id
LEFT JOIN question_version qv ON qv.org_id=q.org_id AND qv.question_id=q.id
    AND qv.id=q.latest_version_id
LEFT JOIN paper_snapshot p ON r.type='SNAPSHOT' AND p.org_id=r.org_id AND p.id=r.id
LEFT JOIN exam_result g ON r.type='RESULT' AND g.org_id=r.org_id AND g.id=r.id
LEFT JOIN exam_attempt a ON r.type='ATTEMPT' AND a.org_id=r.org_id AND a.id=r.id
LEFT JOIN exam_candidate c ON c.org_id=r.org_id AND c.id=COALESCE(g.candidate_id,a.candidate_id)
LEFT JOIN exam_activity e ON e.org_id=c.org_id AND e.id=c.exam_id
WHERE f.org_id=#{org} AND f.space_id=#{space} AND r.stage='SPACE' AND r.available=TRUE
<if test="directory != null">
  <choose>
    <when test='directory == "root"'>AND f.directory_id IS NULL</when>
    <otherwise>AND f.directory_id=#{directory}</otherwise>
  </choose>
</if>
<if test="type != null">AND r.type=#{type}</if>
ORDER BY f.id LIMIT #{limit} OFFSET #{offset}
</script>
""")
  List<RefView> refs(
      String org, String space, String directory, String type, int limit, int offset);

  @Select("SELECT COUNT(*) FROM resource_ref WHERE org_id=#{org} AND space_id=#{space}")
  int refCount(String org, String space);

  @Select(
      "SELECT COUNT(*) FROM resource_ref WHERE org_id=#{org} AND space_id=#{space} AND"
          + " directory_id=#{directory}")
  int directoryRefCount(String org, String space, String directory);

  @Select(
      "SELECT COUNT(*) FROM resource_ref f JOIN resource r ON r.org_id=f.org_id AND"
          + " r.id=f.resource_id WHERE f.org_id=#{org} AND f.space_id=#{space} AND r.type IN"
          + " ('ATTEMPT','RESULT')")
  int privateCount(String org, String space);

  @Select(
      "<script>SELECT COUNT(*) FROM resource_ref WHERE org_id=#{org} AND space_id=#{space} AND"
          + " resource_id=#{resource}<choose><when test='directory == null'> AND directory_id IS"
          + " NULL</when><otherwise> AND directory_id=#{directory}</otherwise></choose></script>")
  int duplicate(String org, String space, String resource, String directory);

  @Insert(
      "INSERT INTO resource_ref(id,org_id,space_id,directory_id,resource_id)"
          + " VALUES(#{id},#{orgId},#{spaceId},#{directoryId},#{resourceId})")
  void insertRef(Ref ref);

  @Delete("DELETE FROM resource_ref WHERE org_id=#{org} AND space_id=#{space} AND id=#{ref}")
  int deleteRef(String org, String space, String ref);

  @Delete("DELETE FROM resource_retirement WHERE org_id=#{org} AND resource_id=#{resource}")
  void restartGrace(String org, String resource);

  @Update(
      "UPDATE resource SET stage='SPACE' WHERE org_id=#{org} AND id=#{id} AND stage='BUSINESS' AND"
          + " available=TRUE")
  int handoff(String org, String id);

  @Select(
      "SELECT MIN(id) FROM resource_ref WHERE org_id=#{org} AND space_id=#{space} AND"
          + " resource_id=#{resource}")
  String resourceRef(String org, String space, String resource);

  @Select(
      "SELECT COUNT(*) FROM exam_archive a JOIN exam_roster_ref r ON r.archive_id=a.id WHERE"
          + " a.org_id=#{org} AND a.space_id=#{space}")
  int archiveCount(String org, String space);
}
