package com.lazy.examsystem.paper.persistence;

import com.lazy.examsystem.paper.persistence.PaperRows.*;
import java.math.BigDecimal;
import java.util.List;
import org.apache.ibatis.annotations.*;

/** 保存组卷草稿、结构、题槽及修订。 */
@Mapper
public interface PaperMapper {
  @Insert(
      "INSERT INTO resource(id,org_id,type,stage,available)"
          + " VALUES(#{id},#{org},'PAPER','BUSINESS',TRUE)")
  void register(String org, String id);

  @Select("SELECT * FROM paper WHERE org_id=#{org} AND id=#{id}")
  Paper paper(String org, String id);

  @Insert(
      "INSERT INTO paper(id,org_id,owner_member_id,title,structure_json,selections_json)"
          + " VALUES(#{id},#{org},#{owner},#{title},#{structure},'{}')")
  void insert(String org, String id, String owner, String title, String structure);

  @Update(
      "UPDATE paper SET"
          + " title=#{title},state=#{state},structure_json=#{structure},selections_json=#{selections},generation_json=#{generation},max_score=#{total},revision=revision+1,updated_at=CURRENT_TIMESTAMP"
          + " WHERE org_id=#{org} AND id=#{id} AND revision=#{revision}")
  int update(
      String org,
      String id,
      long revision,
      String title,
      String state,
      String structure,
      String selections,
      String generation,
      BigDecimal total);

  @Select(
      "SELECT p.id,p.title,p.state,p.revision,p.max_score,p.updated_at FROM paper p JOIN resource r"
          + " ON r.org_id=p.org_id AND r.id=p.id WHERE p.org_id=#{org} AND"
          + " p.owner_member_id=#{owner} AND p.state<>'DISCARDED' AND r.stage='BUSINESS' AND"
          + " r.available=TRUE AND r.type='PAPER' AND p.id>#{after} ORDER BY p.id LIMIT #{limit}")
  List<Summary> list(String org, String owner, String after, int limit);

  @Update(
      "UPDATE paper SET owner_member_id=#{member},revision=revision+1,updated_at=CURRENT_TIMESTAMP"
          + " WHERE org_id=#{org} AND id=#{id} AND revision=#{revision}")
  int transfer(String org, String id, long revision, String member);

  @Update("UPDATE paper SET latest_snapshot_id=#{snapshot} WHERE org_id=#{org} AND id=#{id}")
  void latestSnapshot(String org, String id, String snapshot);

  @Update("UPDATE resource SET available=FALSE WHERE org_id=#{org} AND id=#{id}")
  void unavailable(String org, String id);

  @Select("SELECT COUNT(*) FROM resource_ref WHERE org_id=#{org} AND resource_id=#{id}")
  int refCount(String org, String id);

  @Select(
      "SELECT request_hash,paper_id FROM paper_request WHERE org_id=#{org} AND"
          + " actor_account_id=#{actor} AND request_key=#{key}")
  Receipt receipt(String org, String actor, String key);

  @Insert(
      "INSERT INTO paper_request(org_id,actor_account_id,request_key,request_hash,paper_id)"
          + " VALUES(#{org},#{actor},#{key},#{hash},#{paper})")
  void receiptInsert(String org, String actor, String key, String hash, String paper);
}
