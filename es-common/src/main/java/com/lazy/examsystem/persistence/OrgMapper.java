package com.lazy.examsystem.persistence;

import com.lazy.examsystem.persistence.Rows.*;
import java.time.LocalDateTime;
import java.util.List;
import org.apache.ibatis.annotations.*;

/** 维护机构层级、成员、权限与操作审计的数据库映射。 */
@Mapper
public interface OrgMapper {
  @Select(
      "SELECT id,login_key,password_hash,platform_admin,active FROM account WHERE"
          + " login_key=#{login}")
  Account accountByLogin(String login);

  @Select("SELECT id,login_key,password_hash,platform_admin,active FROM account WHERE id=#{id}")
  Account account(String id);

  @Insert(
      "INSERT INTO account(id,login_key,password_hash,platform_admin,active)"
          + " VALUES(#{id},#{loginKey},#{passwordHash},#{platformAdmin},#{active})")
  void insertAccount(Account a);

  @Select("SELECT * FROM organization WHERE id=#{org} FOR UPDATE")
  Organization lock(String org);

  @Select(value = "SELECT * FROM organization WHERE id=#{org} FOR SHARE", databaseId = "mysql")
  @Select("SELECT * FROM organization WHERE id=#{org} FOR UPDATE")
  Organization share(String org);

  @Select(
      """
      SELECT o.* FROM organization o
      JOIN org_member m ON m.org_id=o.id
      WHERE o.id=#{org} AND m.id=#{member} AND m.account_id=#{account} AND m.active=TRUE
      """)
  Organization organizationForSession(String org, String member, String account);

  @Insert("INSERT INTO organization(id,name,root_node_id) VALUES(#{id},#{name},#{rootNodeId})")
  void insertOrg(Organization o);

  @Update("UPDATE organization SET policy_revision=policy_revision+1 WHERE id=#{org}")
  void bump(String org);

  @Options(flushCache = Options.FlushCachePolicy.TRUE, useCache = false)
  @Select("SELECT policy_revision FROM organization WHERE id=#{org}")
  Long policyRevision(String org);

  @Select("SELECT root_node_id FROM organization WHERE id=#{org}")
  String rootNodeId(String org);

  @Select("SELECT * FROM org_member WHERE org_id=#{org} AND id=#{member}")
  Member memberById(String org, String member);

  @Select("SELECT COUNT(*) FROM org_member WHERE org_id=#{org} AND account_id=#{actor}")
  int boundAccounts(String org, String actor);

  @Select("SELECT * FROM org_member WHERE org_id=#{org} AND account_id=#{actor} AND active=TRUE")
  Member activeMember(String org, String actor);

  record MemberAppointment(String roleId, String nodeId) {}

  @Select(
      """
      SELECT a.role_id,r.node_id FROM role_assignment a
      JOIN org_role r ON r.org_id=a.org_id AND r.id=a.role_id
      WHERE a.org_id=#{org} AND a.member_id=#{member} AND r.deleted=FALSE
      """)
  List<MemberAppointment> memberAppointments(String org, String member);

  @Select(
      "SELECT node_id,member_id FROM node_membership WHERE org_id=#{org} AND member_id=#{member}")
  List<NodeMembership> memberMemberships(String org, String member);

  @Select(
      "SELECT id,org_id,node_id,parent_role_id,name,enabled,effective_mask FROM org_role WHERE org_id=#{org} AND"
          + " node_id=#{node} AND deleted=FALSE")
  List<RoleRule> nodeRoles(String org, String node);

  @Select(
      "SELECT p.role_id,p.code,p.allowed FROM role_capability p JOIN org_role r ON"
          + " r.org_id=p.org_id AND r.id=p.role_id WHERE p.org_id=#{org} AND r.node_id=#{node} AND"
          + " r.deleted=FALSE")
  List<Grant> nodeGrants(String org, String node);

  @Select(
      "SELECT p.role_id,p.space_id,p.access_level FROM role_space_access p JOIN org_role r ON"
          + " r.org_id=p.org_id AND r.id=p.role_id WHERE p.org_id=#{org} AND r.node_id=#{node} AND"
          + " r.deleted=FALSE")
  List<Access> nodeAccesses(String org, String node);

  @Select("SELECT * FROM org_member WHERE org_id=#{org}")
  List<Member> members(String org);

  String ACTIVE_MEMBERS = """
      SELECT m.id,m.org_id,m.account_id,m.name,m.active
      FROM org_member m JOIN account a ON a.id=m.account_id
      WHERE m.org_id=#{org} AND m.active=TRUE AND a.active=TRUE
      """;

  @Select(ACTIVE_MEMBERS)
  List<Member> activeMembers(String org);

  @Select("<script>" + ACTIVE_MEMBERS + """
      AND m.id IN
      <foreach collection="ids" item="id" open="(" separator="," close=")">#{id}</foreach>
      </script>
      """)
  List<Member> activeMembersByIds(@Param("org") String org, @Param("ids") List<String> ids);

  @Insert(
      "INSERT INTO org_member(id,org_id,account_id,name,active)"
          + " VALUES(#{id},#{orgId},#{accountId},#{name},#{active})")
  void insertMember(Member m);

  @Select("SELECT id,org_id,parent_id,name FROM org_node WHERE org_id=#{org} AND deleted=FALSE")
  List<Node> nodes(String org);

  @Insert(
      "INSERT INTO org_node(id,org_id,parent_id,name) VALUES(#{id},#{orgId},#{parentId},#{name})")
  void insertNode(Node n);

  @Select(
      "SELECT id,org_id,node_id,parent_role_id,name,enabled FROM org_role WHERE org_id=#{org} AND"
          + " deleted=FALSE")
  List<Role> roles(String org);

  @Select(
      "SELECT id,org_id,node_id,parent_role_id,name,enabled,effective_mask FROM org_role"
          + " WHERE org_id=#{org} AND deleted=FALSE")
  List<RoleRule> roleRules(String org);

  @Insert(
      """
      INSERT INTO org_role(id,org_id,node_id,parent_role_id,name,enabled,effective_mask)
      VALUES(#{r.id},#{r.orgId},#{r.nodeId},#{r.parentRoleId},#{r.name},#{r.enabled},#{mask})
      """)
  void insertRole(@Param("r") Role role, @Param("mask") int mask);

  @Update(
      """
      <script>
        UPDATE org_role SET effective_mask=#{mask} WHERE org_id=#{org} AND deleted=FALSE
        AND id IN
        <foreach collection="ids" item="id" open="(" separator="," close=")">#{id}</foreach>
      </script>
      """)
  int updateEffectiveMask(@Param("org") String org, @Param("mask") int mask,
      @Param("ids") List<String> ids);

  @Select("SELECT node_id,member_id FROM node_membership WHERE org_id=#{org}")
  List<NodeMembership> memberships(String org);

  @Insert("INSERT INTO node_membership(org_id,node_id,member_id) VALUES(#{org},#{node},#{member})")
  void joinNode(String org, String node, String member);

  @Delete(
      "DELETE FROM node_membership WHERE org_id=#{org} AND node_id=#{node} AND member_id=#{member}")
  void leaveNode(String org, String node, String member);

  enum Category {
    STUDENT,
    STAFF,
    OTHER
  }

  record Affiliation(String nodeId, String memberId, Category category, boolean active) {}

  @Select("SELECT node_id,member_id,category,active FROM membership_category WHERE org_id=#{org}")
  List<Affiliation> affiliations(String org);

  @Delete(
      "DELETE FROM membership_category WHERE org_id=#{org} AND node_id=#{node} AND"
          + " member_id=#{member} AND category=#{category}")
  void removeCategory(String org, String node, String member, Category category);

  @Insert(
      "INSERT INTO membership_category(org_id,node_id,member_id,category,active)"
          + " VALUES(#{org},#{node},#{member},#{category},#{active})")
  void category(String org, String node, String member, Category category, boolean active);

  @Update(
      "UPDATE membership_category SET active=FALSE WHERE org_id=#{org} AND node_id=#{node} AND"
          + " member_id=#{member}")
  void leaveCategories(String org, String node, String member);

  @Update(
      "UPDATE org_member SET active=#{active},account_id=#{account} WHERE org_id=#{org} AND"
          + " id=#{member}")
  void memberState(String org, String member, String account, boolean active);

  @Update(
      "UPDATE org_node SET parent_id=#{parent},deleted=#{deleted} WHERE org_id=#{org} AND"
          + " id=#{node}")
  void nodeState(String org, String node, String parent, boolean deleted);

  @Update(
      "UPDATE org_role SET enabled=#{enabled},parent_role_id=#{parent},deleted=#{deleted} WHERE"
          + " org_id=#{org} AND id=#{role}")
  void roleState(String org, String role, String parent, boolean enabled, boolean deleted);

  @Select("SELECT role_id,member_id FROM role_assignment WHERE org_id=#{org}")
  List<Assignment> assignments(String org);

  @Insert("INSERT INTO role_assignment(org_id,role_id,member_id) VALUES(#{org},#{role},#{member})")
  void assign(String org, String role, String member);

  @Delete(
      "DELETE FROM role_assignment WHERE org_id=#{org} AND role_id=#{role} AND member_id=#{member}")
  int unassign(String org, String role, String member);

  @Select("SELECT role_id,code,allowed FROM role_capability WHERE org_id=#{org}")
  List<Grant> grants(String org);

  @Delete("DELETE FROM role_capability WHERE org_id=#{org} AND role_id=#{role} AND code=#{code}")
  void deleteGrant(String org, String role, String code);

  @Insert(
      "INSERT INTO role_capability(org_id,role_id,code,allowed)"
          + " VALUES(#{org},#{role},#{code},#{allowed})")
  void grant(String org, String role, String code, boolean allowed);

  @Select("SELECT role_id,space_id,access_level FROM role_space_access WHERE org_id=#{org}")
  List<Access> accesses(String org);

  @Select("SELECT COUNT(*) FROM space WHERE org_id=#{org} AND id=#{id}")
  int spaceExists(String org, String id);

  @Insert("INSERT INTO space(id,org_id,name) VALUES(#{id},#{org},#{name})")
  void insertSpace(String id, String org, String name);

  @Delete(
      "DELETE FROM role_space_access WHERE org_id=#{org} AND role_id=#{role} AND space_id=#{space}")
  void deleteAccess(String org, String role, String space);

  @Insert(
      "INSERT INTO role_space_access(org_id,role_id,space_id,access_level)"
          + " VALUES(#{org},#{role},#{space},#{level})")
  void access(String org, String role, String space, int level);

  @Select(
      "SELECT id,actor_account_id,action,target_id,detail,occurred_at,request_id FROM audit_event WHERE"
          + " org_id=#{org} ORDER BY occurred_at DESC,id LIMIT #{limit} OFFSET #{offset}")
  List<Audit> auditPage(String org, int limit, int offset);

  default List<Audit> audits(String org) {
    return auditPage(org, 100, 0);
  }

  @Insert(
      "INSERT INTO audit_event(id,org_id,actor_account_id,action,target_id,detail,request_id)"
          + " VALUES(#{id},#{org},#{actor},#{action},#{target},#{detail},#{requestId})")
  void insertAudit(
      String id, String org, String actor, String action, String target, String detail, String requestId);

  default void audit(String id, String org, String actor, String action, String target, String detail) {
    insertAudit(id, org, actor, action, target, detail,
        com.lazy.examsystem.common.logging.RequestTrace.current());
  }

  @Insert(
      "INSERT INTO previous_member_binding(org_id,member_id,account_id)"
          + " VALUES(#{org},#{member},#{account})")
  void rememberBinding(String org, String member, String account);

  @Delete(
      "DELETE FROM previous_member_binding WHERE org_id=#{org} AND member_id=#{member} AND"
          + " account_id=#{actor}")
  int claimPreviousBinding(String org, String member, String actor);

  @Update(
      "UPDATE org_member SET account_id=#{actor}, active=FALSE WHERE org_id=#{org}"
          + " AND id=#{member} AND account_id IS NULL AND active=FALSE")
  int restoreUnboundMember(String org, String member, String actor);

  record PreviousBinding(
      String orgId, String organizationName, String memberId, String memberName) {}

  @Select(
      """
      SELECT b.org_id,o.name AS organization_name,b.member_id,m.name AS member_name
      FROM previous_member_binding b
      JOIN organization o ON o.id=b.org_id
      JOIN org_member m ON m.org_id=b.org_id AND m.id=b.member_id
      WHERE b.account_id=#{actor} AND m.account_id IS NULL AND m.active=FALSE
      ORDER BY b.org_id,b.member_id LIMIT #{limit} OFFSET #{offset}
      """)
  List<PreviousBinding> previousBindings(String actor, int limit, int offset);

  @Delete("DELETE FROM role_capability WHERE org_id=#{org} AND role_id=#{role}")
  void clearGrants(String org, String role);

  @Delete("DELETE FROM role_space_access WHERE org_id=#{org} AND role_id=#{role}")
  void clearAccess(String org, String role);

  record Receipt(String requestHash, String responseJson) {}

  @Select(
      "SELECT request_hash,response_json FROM org_command_receipt WHERE org_id=#{org} AND"
          + " actor_id=#{actor} AND operation=#{operation} AND request_key=#{key}")
  Receipt receipt(String org, String actor, String operation, String key);

  @Insert(
      "INSERT INTO"
          + " org_command_receipt(org_id,actor_id,operation,request_key,request_hash,response_json,expires_at)"
          + " VALUES(#{org},#{actor},#{operation},#{key},#{hash},#{response},#{end})")
  void insertReceipt(
      String org,
      String actor,
      String operation,
      String key,
      String hash,
      String response,
      java.time.LocalDateTime end);

  @Delete("DELETE FROM org_command_receipt WHERE org_id=#{org} AND expires_at<=CURRENT_TIMESTAMP")
  void expireReceipts(String org);

  @Select(
      "SELECT id,name,root_node_id,policy_revision FROM organization WHERE id IN (SELECT org_id"
          + " FROM org_member WHERE account_id=#{actor} AND active=TRUE) AND id>#{after} ORDER BY"
          + " id LIMIT #{limit}")
  List<Organization> organizations(String actor, String after, int limit);

  @Select("SELECT * FROM org_member WHERE org_id=#{org} AND id>#{after} ORDER BY id LIMIT #{limit}")
  List<Member> memberPage(String org, String after, int limit);

  @Select(
      "SELECT id,org_id,parent_id,name FROM org_node WHERE org_id=#{org} AND deleted=FALSE AND"
          + " id>#{after} ORDER BY id LIMIT #{limit}")
  List<Node> nodePage(String org, String after, int limit);

  @Select(
      "SELECT id,org_id,node_id,parent_role_id,name,enabled FROM org_role WHERE org_id=#{org} AND"
          + " deleted=FALSE AND id>#{after} ORDER BY id LIMIT #{limit}")
  List<Role> rolePage(String org, String after, int limit);

  @Select(
      """
<script>SELECT id,actor_account_id,action,target_id,detail,occurred_at,request_id FROM audit_event WHERE org_id=#{org}
<if test='action!=null'> AND action=#{action}</if>
<if test='target!=null'> AND target_id=#{target}</if>
<if test='by!=null'> AND actor_account_id=#{by}</if>
<if test='beforeAt != null'>
  AND (occurred_at &lt; #{beforeAt} OR (occurred_at = #{beforeAt} AND id &gt; #{beforeId}))
</if>
ORDER BY occurred_at DESC,id LIMIT #{limit} OFFSET #{offset}</script>
""")
  List<Audit> filteredAudit(
      String org, String action, String target, String by, int limit, int offset,
      LocalDateTime beforeAt, String beforeId);

  record LearningPolicy(int sessionSeconds, int scoreSeconds) {}

  @Select("SELECT session_seconds,score_seconds FROM learning_policy WHERE org_id=#{org}")
  LearningPolicy learningPolicy(String org);

  @Delete("DELETE FROM learning_policy WHERE org_id=#{org}")
  void clearLearningPolicy(String org);

  @Insert(
      "INSERT INTO learning_policy(org_id,session_seconds,score_seconds)"
          + " VALUES(#{org},#{session},#{score})")
  void setLearningPolicy(String org, int session, int score);
}
