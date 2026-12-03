package com.lazy.examsystem.auth.persistence;

import org.apache.ibatis.annotations.*;

/** 读写凭据状态、账号版本与待处理的会话失效任务。 */
@Mapper
public interface SessionAccountMapper {
  record Credentials(String id, String passwordHash, boolean active, long authVersion) {}

  record Status(boolean active, long authVersion) {}

  @Select("SELECT id,password_hash,active,auth_version FROM account WHERE login_key=#{login}")
  Credentials credentials(String login);

  @Select("SELECT id,password_hash,active,auth_version FROM account WHERE id=#{id}")
  Credentials account(String id);

  @Select("SELECT active,auth_version FROM account WHERE id=#{id}")
  Status status(String id);

  @Update(
      "UPDATE account SET auth_version=auth_version+1 WHERE id=#{id} AND active=TRUE AND"
          + " auth_version=#{version}")
  int advance(String id, long version);

  @Update(
      "UPDATE account SET password_hash=#{hash},auth_version=auth_version+1 WHERE id=#{id} AND"
          + " active=TRUE AND auth_version=#{version}")
  int changePassword(String id, long version, String hash);

  record Invalidation(String id, String accountId) {}

  // 与账号版本变更同事务入队，Redis 删除失败后可以重试。
  @Insert("INSERT INTO auth_invalidation(id,account_id) VALUES(#{id},#{accountId})")
  void enqueue(String id, String accountId);

  @Select("SELECT id,account_id FROM auth_invalidation ORDER BY queued_at,id LIMIT 100")
  java.util.List<Invalidation> pending();

  @Delete("DELETE FROM auth_invalidation WHERE id=#{id}")
  void acknowledge(String id);
}
