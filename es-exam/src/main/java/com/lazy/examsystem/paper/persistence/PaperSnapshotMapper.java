package com.lazy.examsystem.paper.persistence;

import com.lazy.examsystem.paper.model.PaperSnapshotModel.*;
import java.util.List;
import org.apache.ibatis.annotations.*;

/** 保存整卷快照及其冻结的题目版本关系。 */
@Mapper
public interface PaperSnapshotMapper {
  @Insert(
      "INSERT INTO resource(id,org_id,type,stage,available)"
          + " VALUES(#{id},#{org},'SNAPSHOT','BUSINESS',TRUE)")
  void register(String org, String id);

  @Select(
      "SELECT id,paper_id,snapshot_no,from_revision,title,max_score,body_json,created_at FROM"
          + " paper_snapshot WHERE org_id=#{org} AND id=#{snapshot}")
  PublicRow publicSnapshot(String org, String snapshot);

  @Select("SELECT answers_json FROM paper_snapshot WHERE org_id=#{org} AND id=#{snapshot}")
  String answerJson(String org, String snapshot);

  @Select("SELECT * FROM paper_snapshot WHERE org_id=#{org} AND paper_id=#{paper} AND id=#{id}")
  Row snapshot(String org, String paper, String id);

  @Select(
      "SELECT COALESCE(MAX(snapshot_no),0)+1 FROM paper_snapshot WHERE org_id=#{org} AND"
          + " paper_id=#{paper}")
  int nextNumber(String org, String paper);

  @Insert(
      "INSERT INTO"
          + " paper_snapshot(id,org_id,paper_id,snapshot_no,from_revision,schema_version,title,max_score,body_json,answers_json,content_hash,submission_hash)"
          + " VALUES(#{id},#{orgId},#{paperId},#{snapshotNo},#{fromRevision},#{schemaVersion},#{title},#{maxScore},#{bodyJson},#{answersJson},#{contentHash},#{submissionHash})")
  void insert(Row snapshot);

  @Select(
      "SELECT id,snapshot_no,from_revision,title,max_score,created_at FROM paper_snapshot WHERE"
          + " org_id=#{org} AND paper_id=#{paper} AND snapshot_no>#{after} ORDER BY snapshot_no"
          + " LIMIT #{limit}")
  List<Info> list(String org, String paper, int after, int limit);

  @Insert(
      "INSERT INTO resource_attachment(org_id,resource_id,part_key,attachment_id,purpose)"
          + " VALUES(#{org},#{snapshot},#{position},#{file},#{purpose})")
  void retain(String org, String snapshot, String position, String file, String purpose);

  @Select(
      "SELECT COUNT(*) FROM resource_attachment WHERE org_id=#{org} AND resource_id=#{snapshot} AND"
          + " part_key=#{position} AND attachment_id=#{file} AND purpose=#{purpose}")
  int holds(String org, String snapshot, String position, String file, String purpose);

  @Select(
      "SELECT COUNT(*) FROM resource_attachment a JOIN paper_snapshot s ON s.org_id=a.org_id AND"
          + " s.id=a.resource_id JOIN resource r ON r.org_id=s.org_id AND r.id=s.id WHERE"
          + " a.org_id=#{org} AND s.paper_id=#{paper} AND a.attachment_id=#{file} AND"
          + " a.purpose=#{purpose} AND r.available=TRUE AND r.stage='BUSINESS'")
  int paperFileHolds(String org, String paper, String file, String purpose);
}
