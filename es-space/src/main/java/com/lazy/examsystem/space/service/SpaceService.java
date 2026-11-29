package com.lazy.examsystem.space.service;

import static com.lazy.examsystem.common.DomainException.require;

import com.lazy.examsystem.identity.OrganizationAccess;
import com.lazy.examsystem.persistence.*;
import com.lazy.examsystem.persistence.SpaceRows.*;
import com.lazy.examsystem.space.SpaceAccess;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
public class SpaceService {
  private final SpaceMapper db;
  private final OrgMapper orgs;
  private final SpaceAccess access;
  private final OrganizationAccess organization;

  public SpaceService(
      SpaceMapper db, OrgMapper orgs, SpaceAccess access, OrganizationAccess organization) {
    this.db = db;
    this.orgs = orgs;
    this.access = access;
    this.organization = organization;
  }

  public record SpaceView(Space space, int effectiveLevel, int configuredLevel) {}

  public record Page<T>(List<T> items, String nextCursor) {}

  private void lock(String org) {
    require(orgs.lock(org) != null, 404, "机构不存在");
  }

  private void audit(String org, String actor, String action, String target, String detail) {
    orgs.audit(UUID.randomUUID().toString(), org, actor, action, target, detail);
    orgs.bump(org);
  }

  private String summary(Space s) {
    return "name="
        + s.name()
        + ", status="
        + s.status()
        + ", publicRead="
        + s.publicRead()
        + ", revision="
        + s.revision()
        + ", descriptionMD5="
        + org.springframework.util.DigestUtils.md5DigestAsHex(
            s.description().getBytes(java.nio.charset.StandardCharsets.UTF_8));
  }

  private void paging(int limit, int offset) {
    require(limit >= 1 && limit <= 100 && offset >= 0 && offset <= 100000, 400, "分页参数不合法");
  }

  @Transactional(readOnly = true)
  public Page<SpaceView> list(
      String org, String actor, boolean publicOnly, String after, int limit) {
    paging(limit, 0);
    require(after.length() <= 36, 400, "游标不合法");
    if (!publicOnly) organization.member(org, actor);
    java.util.function.ToIntFunction<String> levels =
        publicOnly ? ignored -> 0 : access.configuredLevels(org, actor);
    List<SpaceView> out = new ArrayList<>();
    var rows = db.page(org, after, 200);
    String cursor = after;
    for (Space s : rows) {
      cursor = s.id();
      int configured = levels.applyAsInt(s.id());
      int effective = access.effectiveLevel(s, configured);
      if (s.status() != Status.DELETED && (effective > 0 || !publicOnly && configured == 3))
        out.add(new SpaceView(s, effective, configured));
      if (out.size() == limit) return new Page<>(List.copyOf(out), cursor);
    }
    return new Page<>(List.copyOf(out), rows.size() == 200 ? cursor : null);
  }

  @Transactional(readOnly = true)
  public SpaceView read(String org, String actor, String space, boolean publicOnly) {
    Space s = db.space(org, space);
    if (publicOnly) {
      require(s != null && s.status() == Status.ACTIVE && s.publicRead(), 404, "空间不存在或不可访问");
      return new SpaceView(s, 1, 0);
    }
    organization.member(org, actor);
    require(s != null && s.status() != Status.DELETED, 404, "空间不存在或不可访问");
    int configured = access.configuredLevel(org, actor, space);
    int effective = access.effectiveLevel(s, configured);
    require(effective >= 1 || configured == 3, 404, "空间不存在或不可访问");
    return new SpaceView(s, effective, configured);
  }

  public Space update(
      String org,
      String actor,
      String space,
      long revision,
      String name,
      String description,
      Status status,
      boolean publicRead) {
    lock(org);
    organization.member(org, actor);
    Space old = access.requireLevel(org, actor, space, 3, true);
    require(old.revision() == revision, 409, "空间版本已变化");
    require(status != Status.DELETED, 400, "请使用删除命令");
    require(
        !publicRead || (db.privateCount(org, space) == 0 && db.archiveCount(org, space) == 0),
        409,
        "包含个人答卷或成绩的空间不能公开");
    // 正式考试归档空间包含个人资料，即使移除了部分引用也不能对外开放。
    Space next = new Space(space, org, name, description, status, publicRead, revision);
    require(db.update(next) == 1, 409, "空间版本已变化");
    audit(org, actor, "UPDATE_SPACE", space, "before=" + summary(old) + "; after=" + summary(next));
    return db.space(org, space);
  }

  public void delete(String org, String actor, String space, long revision) {
    lock(org);
    organization.member(org, actor);
    Space old = access.requireLevel(org, actor, space, 3, true);
    require(old.revision() == revision, 409, "空间版本已变化");
    require(
        db.refCount(org, space) == 0
            && db.archiveCount(org, space) == 0
            && db.directories(org, space, 1, 0).isEmpty(),
        409,
        "请先清理引用和目录，不会级联删除资源");
    require(
        db.update(
                new Space(
                    space, org, old.name(), old.description(), Status.DELETED, false, revision))
            == 1,
        409,
        "空间版本已变化");
    audit(org, actor, "DELETE_SPACE", space, "before=" + summary(old));
  }

  @Transactional(readOnly = true)
  public List<Directory> directories(
      String org, String actor, String space, boolean publicOnly, int limit, int offset) {
    paging(limit, offset);
    if (publicOnly) read(org, null, space, true);
    else {
      organization.member(org, actor);
      access.requireLevel(org, actor, space, 1, false);
    }
    return db.directories(org, space, limit, offset);
  }

  private void directory(String org, String space, String id) {
    if (id != null) require(db.directory(org, space, id) != null, 404, "目录不属于该空间");
  }

  public Directory createDirectory(
      String org, String actor, String space, String parent, String name) {
    lock(org);
    organization.member(org, actor);
    access.requireLevel(org, actor, space, 2, false);
    directory(org, space, parent);
    Directory d = new Directory(UUID.randomUUID().toString(), org, space, parent, name, 0);
    db.insertDirectory(d);
    audit(org, actor, "CREATE_DIRECTORY", d.id(), name);
    return d;
  }

  public Directory renameDirectory(
      String org, String actor, String space, String id, long revision, String name) {
    lock(org);
    organization.member(org, actor);
    access.requireLevel(org, actor, space, 2, false);
    Directory old = db.directory(org, space, id);
    require(old != null, 404, "目录不存在");
    require(old.revision() == revision, 409, "目录版本已变化");
    require(
        db.rename(new Directory(id, org, space, old.parentId(), name, revision)) == 1,
        409,
        "目录版本已变化");
    audit(org, actor, "RENAME_DIRECTORY", id, "before=" + old.name() + "; after=" + name);
    return db.directory(org, space, id);
  }

  public void deleteDirectory(String org, String actor, String space, String id, long revision) {
    lock(org);
    organization.member(org, actor);
    access.requireLevel(org, actor, space, 2, false);
    Directory old = db.directory(org, space, id);
    require(old != null, 404, "目录不存在");
    require(old.revision() == revision, 409, "目录版本已变化");
    require(
        db.childCount(org, space, id) == 0 && db.directoryRefCount(org, space, id) == 0,
        409,
        "只能删除无子目录且无引用的目录");
    db.deleteDirectory(org, space, id);
    audit(org, actor, "DELETE_DIRECTORY", id, old.name());
  }

  @Transactional(readOnly = true)
  public List<Rows.Access> grants(String org, String actor, String space) {
    organization.member(org, actor);
    access.requireLevel(org, actor, space, 3, true);
    return orgs.accesses(org).stream().filter(a -> a.spaceId().equals(space)).toList();
  }

  @Transactional(readOnly = true)
  public List<RefView> refs(
      String org, String actor, String space, boolean publicOnly, int limit, int offset) {
    return refs(org, actor, space, publicOnly, null, null, limit, offset);
  }

  public enum ReferenceType {
    QUESTION,
    PAPER,
    SNAPSHOT,
    ATTEMPT,
    RESULT
  }

  @Transactional(readOnly = true)
  public List<RefView> refs(
      String org,
      String actor,
      String space,
      boolean publicOnly,
      String directoryId,
      ReferenceType type,
      int limit,
      int offset) {
    paging(limit, offset);
    if (publicOnly) read(org, null, space, true);
    else {
      organization.member(org, actor);
      access.requireLevel(org, actor, space, 1, false);
    }
    if (!"root".equals(directoryId)) directory(org, space, directoryId);
    return db.refs(org, space, directoryId, type == null ? null : type.name(), limit, offset);
  }

  /** 共享时添加指向同一资源的新引用，分别校验来源管理权和目标维护权。 */
  public Ref attach(String org, String actor, String space, String sourceRef, String directory) {
    lock(org);
    organization.member(org, actor);
    access.requireLevel(org, actor, space, 2, false);
    directory(org, space, directory);
    Ref source = db.ref(org, sourceRef);
    require(source != null, 404, "来源引用不存在");
    access.requireReference(org, actor, source.spaceId(), sourceRef, 3);
    Resource resource = db.resource(org, source.resourceId());
    require(!Set.of("ATTEMPT", "RESULT").contains(resource.type()), 409, "个人考试资源须由归档业务成套交接");
    require(db.duplicate(org, space, source.resourceId(), directory) == 0, 409, "该位置已存在引用");
    Ref result = new Ref(UUID.randomUUID().toString(), org, space, directory, resource.id());
    db.insertRef(result);
    audit(
        org, actor, "ATTACH_REFERENCE", result.id(), "sourceRef=" + sourceRef + "; space=" + space);
    return result;
  }

  public void removeRef(String org, String actor, String space, String ref) {
    lock(org);
    organization.member(org, actor);
    access.requireLevel(org, actor, space, 2, false);
    Ref f = db.ref(org, ref);
    require(f != null && f.spaceId().equals(space), 404, "引用不存在");
    require(db.deleteRef(org, space, ref) == 1, 409, "引用已变化");
    db.restartGrace(org, f.resourceId());
    audit(org, actor, "REMOVE_REFERENCE", ref, "resource=" + f.resourceId() + "; space=" + space);
  }
}
