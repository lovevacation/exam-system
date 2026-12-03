package com.lazy.examsystem.organization.service;

import static com.lazy.examsystem.common.DomainException.require;

import com.lazy.examsystem.identity.service.PlatformEntitlements;
import com.lazy.examsystem.identity.service.PlatformEntitlements.VipStatus;
import com.lazy.examsystem.persistence.PlatformEntitlementMapper;
import com.lazy.examsystem.persistence.PlatformEntitlementMapper.PublicOrganization;
import com.lazy.examsystem.persistence.PlatformEntitlementMapper.Vip;
import java.time.LocalDateTime;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 平台管理员按账号管理 VIP 生命周期，当前权益由共享的访问规则推导。 */
@Service
public class PlatformEntitlementService {
  public record VipView(
      VipStatus status, LocalDateTime startsAt, LocalDateTime expiresAt,
      LocalDateTime revokedAt, long revision) {}

  public record PublicOrganizations(List<PublicOrganization> items, String nextCursor) {}

  private final OrganizationService organizations;
  private final PlatformEntitlements entitlements;
  private final PlatformEntitlementMapper db;

  public PlatformEntitlementService(
      OrganizationService organizations, PlatformEntitlements entitlements, PlatformEntitlementMapper db) {
    this.organizations = organizations;
    this.entitlements = entitlements;
    this.db = db;
  }

  private VipView view(Vip vip) {
    return vip == null ? new VipView(VipStatus.NONE, null, null, null, 0)
        : new VipView(entitlements.status(vip), vip.startsAt(), vip.expiresAt(), vip.revokedAt(), vip.revision());
  }

  @Transactional(readOnly = true)
  public VipView vip(String actor, String account) {
    organizations.platform(actor);
    require(db.activeAccount(account) != null, 404, "未找到有效账号");
    return view(db.vip(account));
  }

  @Transactional
  public VipView grant(
      String actor, String account, long revision, LocalDateTime startsAt, LocalDateTime expiresAt) {
    organizations.platform(actor);
    require(startsAt.isBefore(expiresAt) && entitlements.now().isBefore(expiresAt), 400, "VIP 有效期不合法");
    require(db.lockAccount(account) != null, 404, "未找到有效账号");
    // 先锁主账号行，首次开通时即使 VIP 行尚不存在，也能串行校验修订。
    var current = db.lockVip(account);
    require((current == null ? 0 : current.revision()) == revision, 409, "VIP 权益已变化");
    if (revision == 0) db.grant(account, startsAt, expiresAt, actor);
    else require(db.change(account, startsAt, expiresAt, revision, actor) == 1, 409, "VIP 权益已变化");
    organizations.auditPlatform(actor, "GRANT_VIP", account);
    return view(db.vip(account));
  }

  @Transactional
  public VipView revoke(String actor, String account, long revision) {
    organizations.platform(actor);
    require(db.lockAccount(account) != null, 404, "未找到有效账号");
    // 保留已撤销记录及其修订，旧页面的操作会在修订校验时被拒绝。
    require(db.revoke(account, revision, entitlements.now(), actor) == 1, 409, "VIP 权益已撤销或已变化");
    organizations.auditPlatform(actor, "REVOKE_VIP", account);
    return view(db.vip(account));
  }

  @Transactional(readOnly = true)
  public PublicOrganizations directory(String after, int limit) {
    require(after.length() <= 36 && limit >= 1 && limit <= 100, 400, "分页参数不合法");
    var rows = db.publicOrganizations(after, limit);
    return new PublicOrganizations(rows, rows.size() == limit ? rows.getLast().id() : null);
  }
}
