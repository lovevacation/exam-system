package com.lazy.examsystem.persistence;

import java.time.LocalDateTime;
import java.util.List;
import org.apache.ibatis.annotations.*;

/** 持久化 VIP 权益及对外可见的机构目录。 */
@Mapper
public interface PlatformEntitlementMapper {
  record Vip(LocalDateTime startsAt, LocalDateTime expiresAt, LocalDateTime revokedAt, long revision) {}

  record PublicOrganization(String id, String name) {}

  @Select("SELECT id FROM account WHERE id=#{account} AND active=TRUE")
  String activeAccount(String account);

  @Select("SELECT id FROM account WHERE id=#{account} AND active=TRUE FOR UPDATE")
  String lockAccount(String account);

  @Select("SELECT starts_at,expires_at,revoked_at,revision FROM account_vip WHERE account_id=#{account}")
  Vip vip(String account);

  @Select("SELECT starts_at,expires_at,revoked_at,revision FROM account_vip WHERE account_id=#{account} FOR UPDATE")
  Vip lockVip(String account);

  @Insert("""
      INSERT INTO account_vip(account_id,starts_at,expires_at,revoked_at,revision,updated_by)
      VALUES(#{account},#{startsAt},#{expiresAt},NULL,1,#{actor})
      """)
  void grant(String account, LocalDateTime startsAt, LocalDateTime expiresAt, String actor);

  @Update("""
      UPDATE account_vip SET starts_at=#{startsAt},expires_at=#{expiresAt},
        revoked_at=NULL,revision=revision+1,updated_by=#{actor}
      WHERE account_id=#{account} AND revision=#{revision}
      """)
  int change(String account, LocalDateTime startsAt, LocalDateTime expiresAt, long revision, String actor);

  @Update("""
      UPDATE account_vip SET revoked_at=#{now},revision=revision+1,updated_by=#{actor}
      WHERE account_id=#{account} AND revision=#{revision} AND revoked_at IS NULL
      """)
  int revoke(String account, long revision, LocalDateTime now, String actor);

  @Select("""
      SELECT o.id,o.name FROM organization o WHERE o.id>#{after} AND EXISTS (
        SELECT 1 FROM space s WHERE s.org_id=o.id AND s.public_read=TRUE AND s.status='ACTIVE'
      ) ORDER BY o.id LIMIT #{limit}
      """)
  List<PublicOrganization> publicOrganizations(String after, int limit);
}
