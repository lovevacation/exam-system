package com.lazy.examsystem.organization.service;

import static com.lazy.examsystem.common.DomainException.require;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.lazy.examsystem.identity.service.OrganizationAccess;
import com.lazy.examsystem.persistence.OrgMapper;
import java.security.MessageDigest;
import java.time.*;
import java.util.HexFormat;
import java.util.function.Supplier;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 定义机构管理入口所用的变更命令。 */
@Service
public class OrganizationCommands {
  private final OrgMapper db;
  private final OrganizationAccess access;
  private final ObjectMapper json;

  public OrganizationCommands(OrgMapper db, OrganizationAccess access, ObjectMapper json) {
    this.db = db;
    this.access = access;
    this.json = json;
  }

  @Transactional
  public <T> T create(
      String org,
      String actor,
      OrganizationService.ManagementContext context,
      String target,
      String operation,
      String key,
      Long revision,
      Object input,
      Class<T> type,
      Supplier<T> write) {
    var o = db.lock(org);
    require(o != null, 404, "机构不存在");
    var person = access.member(org, actor);
    var graph = access.graph(org);
    String scope =
        context.contextNodeId() != null
            ? context.contextNodeId()
            : graph.role(context.actorRole()).nodeId();
    context.managers(graph, person.id(), target == null ? scope : target);
    try {
      String hash = null;
      if (key != null) {
        require(!key.isBlank() && key.length() <= 100, 400, "幂等键无效");
        hash =
            HexFormat.of()
                .formatHex(
                    MessageDigest.getInstance("SHA-256").digest(json.writeValueAsBytes(input)));
        db.expireReceipts(org);
        var receipt = db.receipt(org, actor, operation, key);
        if (receipt != null) {
          require(hash.equals(receipt.requestHash()), 409, "幂等键已用于不同请求");
          return json.readValue(receipt.responseJson(), type);
        }
      }
      require(revision == null || revision == o.policyRevision(), 409, "机构策略已变化");
      var result = write.get();
      if (key != null)
        db.insertReceipt(
            org,
            actor,
            operation,
            key,
            hash,
            json.writeValueAsString(result),
            LocalDateTime.now(ZoneOffset.UTC).plusDays(1));
      return result;
    } catch (java.io.IOException | java.security.NoSuchAlgorithmException e) {
      throw new IllegalStateException(e);
    }
  }
}
