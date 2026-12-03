package com.lazy.examsystem.identity.service;

import static com.lazy.examsystem.common.DomainException.require;

import com.lazy.examsystem.common.permission.Capability;
import com.lazy.examsystem.persistence.PlatformEntitlementMapper;
import com.lazy.examsystem.persistence.PlatformEntitlementMapper.Vip;
import com.lazy.examsystem.persistence.SpaceRows.Ref;
import com.lazy.examsystem.space.service.SpaceAccess;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import org.springframework.stereotype.Service;

/** 平台等级按账号计算。机构 AI 再检查该机构的成员关系和角色授权。 */
@Service
public class PlatformEntitlements {
  public enum Tier { GUEST, USER, VIP }
  public enum VipStatus { NONE, SCHEDULED, ACTIVE, EXPIRED, REVOKED }

  public record Access(Tier tier, boolean organizationPublicRead, boolean platformAi) {}
  public record OrganizationAi(boolean organizationGrant, boolean vipGrant, boolean allowed) {}

  private final PlatformEntitlementMapper db;
  private final OrganizationAccess organizations;
  private final SpaceAccess spaces;

  public PlatformEntitlements(
      PlatformEntitlementMapper db, OrganizationAccess organizations, SpaceAccess spaces) {
    this.db = db;
    this.organizations = organizations;
    this.spaces = spaces;
  }

  public LocalDateTime now() {
    return LocalDateTime.now(ZoneOffset.UTC);
  }

  public VipStatus status(Vip vip) {
    if (vip == null) return VipStatus.NONE;
    if (vip.revokedAt() != null) return VipStatus.REVOKED;
    // 生效时刻包含在有效期内，到期时刻起即降回普通用户。
    var time = now();
    if (time.isBefore(vip.startsAt())) return VipStatus.SCHEDULED;
    return time.isBefore(vip.expiresAt()) ? VipStatus.ACTIVE : VipStatus.EXPIRED;
  }

  public Access access(String actor) {
    if (!organizations.authenticatedAccount(actor)) return new Access(Tier.GUEST, false, false);
    // 从当前权益记录判断，既有会话也能感知到期和撤销。
    boolean vip = status(db.vip(actor)) == VipStatus.ACTIVE;
    return new Access(vip ? Tier.VIP : Tier.USER, true, vip);
  }

  public void requirePlatformAi(String actor) {
    require(access(actor).platformAi(), 403, "平台 AI 需要当前有效的 VIP 权益");
  }

  public OrganizationAi organizationAi(String org, String actor) {
    // 使用机构 AI 时，两种授权来源都要求有效成员关系，正文读权限由具体资源入口校验。
    var member = organizations.member(org, actor);
    boolean local = organizations.graph(org, member.id())
        .allowsOperation(member.id(), null, Capability.AI_USE);
    boolean vip = status(db.vip(actor)) == VipStatus.ACTIVE;
    return new OrganizationAi(local, vip, local || vip);
  }

  /** 校验同机构引用，调用方仍须应用资源类型与业务场景的正文访问规则。 */
  public Ref requireOrganizationReference(String org, String actor, String space, String ref) {
    require(organizationAi(org, actor).allowed(), 403, "当前账号没有该机构的 AI 使用资格");
    return spaces.requireReference(org, actor, space, ref, 1);
  }
}
