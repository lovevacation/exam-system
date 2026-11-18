package com.lazy.examsystem.persistence;

import com.lazy.examsystem.persistence.Rows.*;
import java.util.List;
import org.apache.ibatis.annotations.*;

@Mapper
public interface OrgMapper {
  @Select("SELECT * FROM account WHERE login_key=#{login}")
  Account accountByLogin(String login);

  @Select("SELECT * FROM account WHERE id=#{id}")
  Account account(String id);

  @Insert(
      "INSERT INTO account(id,login_key,password_hash,platform_admin,active)"
          + " VALUES(#{id},#{loginKey},#{passwordHash},#{platformAdmin},#{active})")
  void insertAccount(Account a);

  @Select("SELECT * FROM organization WHERE id=#{org} FOR UPDATE")
  Organization lock(String org);

  @Insert("INSERT INTO organization(id,name,root_node_id) VALUES(#{id},#{name},#{rootNodeId})")
  void insertOrg(Organization o);

  @Update("UPDATE organization SET policy_revision=policy_revision+1 WHERE id=#{org}")
  void bump(String org);

  @Select("SELECT * FROM org_member WHERE org_id=#{org}")
  List<Member> members(String org);

  @Insert(
      "INSERT INTO org_member(id,org_id,account_id,name,active)"
          + " VALUES(#{id},#{orgId},#{accountId},#{name},#{active})")
  void insertMember(Member m);

  @Select("SELECT * FROM org_node WHERE org_id=#{org}")
  List<Node> nodes(String org);

  @Insert(
      "INSERT INTO org_node(id,org_id,parent_id,name) VALUES(#{id},#{orgId},#{parentId},#{name})")
  void insertNode(Node n);

  @Select("SELECT * FROM org_role WHERE org_id=#{org}")
  List<Role> roles(String org);

  @Insert(
      "INSERT INTO org_role(id,org_id,node_id,parent_role_id,name,enabled)"
          + " VALUES(#{id},#{orgId},#{nodeId},#{parentRoleId},#{name},#{enabled})")
  void insertRole(Role r);

  @Select("SELECT node_id,member_id FROM node_membership WHERE org_id=#{org}")
  List<NodeMembership> memberships(String org);

  @Insert("INSERT INTO node_membership(org_id,node_id,member_id) VALUES(#{org},#{node},#{member})")
  void joinNode(String org, String node, String member);

  @Delete(
      "DELETE FROM node_membership WHERE org_id=#{org} AND node_id=#{node} AND member_id=#{member}")
  void leaveNode(String org, String node, String member);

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
      "SELECT id,actor_account_id,action,target_id,detail,occurred_at FROM audit_event WHERE"
          + " org_id=#{org} ORDER BY occurred_at DESC,id LIMIT #{limit} OFFSET #{offset}")
  List<Audit> auditPage(String org, int limit, int offset);

  default List<Audit> audits(String org) {
    return auditPage(org, 100, 0);
  }

  @Insert(
      "INSERT INTO audit_event(id,org_id,actor_account_id,action,target_id,detail)"
          + " VALUES(#{id},#{org},#{actor},#{action},#{target},#{detail})")
  void audit(String id, String org, String actor, String action, String target, String detail);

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
