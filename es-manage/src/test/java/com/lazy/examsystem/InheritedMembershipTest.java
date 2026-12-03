package com.lazy.examsystem;

import static org.junit.jupiter.api.Assertions.*;

import com.lazy.examsystem.common.*;
import com.lazy.examsystem.common.permission.Capability;
import com.lazy.examsystem.organization.service.OrganizationService;
import com.lazy.examsystem.persistence.*;
import com.lazy.examsystem.persistence.Rows.*;
import com.lazy.examsystem.space.service.SpaceService;
import java.util.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.crypto.password.PasswordEncoder;

@SpringBootTest(
    properties = {
      "spring.datasource.url=jdbc:h2:mem:inheritance;DB_CLOSE_DELAY=-1",
      "exam.bootstrap.login=",
      "exam.bootstrap.password="
    })
class InheritedMembershipTest {
  @Autowired OrganizationService service;
  @Autowired OrgMapper db;
  @Autowired SpaceService spaces;
  @Autowired PasswordEncoder encoder;
  String platform,
      admin,
      org,
      root,
      manager,
      teacher,
      classOne,
      classTwo,
      oneTeacher,
      twoTeacher,
      person,
      member,
      space;

  @BeforeEach
  void setup() {
    platform = UUID.randomUUID().toString();
    db.insertAccount(
        new Account(platform, platform, encoder.encode("test-password-123"), true, true));
    admin = service.createAccount(platform, UUID.randomUUID().toString(), "test-password-123");
    var o = service.create(platform, "成员继承", admin);
    org = o.id();
    root = o.rootNodeId();
    manager = db.roles(org).getFirst().id();
    classOne = service.addNode(org, admin, manager, root, "一班").id();
    classTwo = service.addNode(org, admin, manager, root, "二班").id();
    teacher = service.addRole(org, admin, manager, root, null, "教师").id();
    service.configure(org, admin, manager, teacher, Capability.GRADE, true);
    oneTeacher = service.addRole(org, admin, manager, classOne, teacher, "一班教师").id();
    twoTeacher = service.addRole(org, admin, manager, classTwo, teacher, "二班教师").id();
    person = service.createAccount(platform, UUID.randomUUID().toString(), "test-password-123");
    member = service.addMember(org, admin, manager, person, "张老师").id();
    service.appointment(org, admin, manager, teacher, member, true);
    space = service.createSpace(org, admin, manager, "资料");
    service.configureSpace(org, admin, manager, teacher, space, 1);
  }

  @Test
  void intersectionDoesNotCopyWholeParentRoster() {
    assertFalse(service.graph(org).held(member).stream().anyMatch(r -> r.id().equals(oneTeacher)));
    service.nodeMembership(org, admin, manager, classOne, member, true);
    var g = service.graph(org);
    assertTrue(g.held(member).stream().anyMatch(r -> r.id().equals(oneTeacher)));
    assertFalse(g.held(member).stream().anyMatch(r -> r.id().equals(twoTeacher)));
    assertTrue(
        db.assignments(org).stream()
            .noneMatch(a -> a.memberId().equals(member) && a.roleId().equals(oneTeacher)));
  }

  @Test
  void localOverlayAppliesThroughActualSpaceGate() {
    service.configureSpace(org, admin, manager, oneTeacher, space, 0);
    service.nodeMembership(org, admin, manager, classOne, member, true);
    assertThrows(DomainException.class, () -> spaces.read(org, person, space, false));
    service.configureSpace(org, admin, manager, twoTeacher, space, 2);
    service.nodeMembership(org, admin, manager, classTwo, member, true);
    assertEquals(2, spaces.read(org, person, space, false).effectiveLevel());
  }

  @Test
  void contextualPermissionRequiresLocalEntryButNotRepeatedAppointment() {
    service.nodeMembership(org, admin, manager, classOne, member, true);
    assertFalse(service.graph(org).allowed(member, classOne, Capability.EXAM_ORGANIZE));
    service.configure(org, admin, manager, oneTeacher, Capability.EXAM_ORGANIZE, true);
    assertTrue(service.graph(org).allowed(member, classOne, Capability.EXAM_ORGANIZE));
    assertFalse(service.graph(org).allowed(member, classTwo, Capability.EXAM_ORGANIZE));
  }

  @Test
  void leavingPopulationRemovesInheritedClassification() {
    service.nodeMembership(org, admin, manager, classOne, member, true);
    service.nodeMembership(org, admin, manager, classOne, member, false);
    assertFalse(service.graph(org).inheritedMember(member, oneTeacher));
    assertTrue(service.graph(org).held(member).stream().anyMatch(r -> r.id().equals(teacher)));
  }

  @Test
  void parentRemovalUpdatesInheritedRosterButExplicitLocalAppointmentSurvives() {
    service.nodeMembership(org, admin, manager, classOne, member, true);
    service.appointment(org, admin, manager, twoTeacher, member, true);
    service.appointment(org, admin, manager, teacher, member, false);
    assertFalse(service.graph(org).inheritedMember(member, oneTeacher));
    assertTrue(service.graph(org).held(member).stream().anyMatch(r -> r.id().equals(twoTeacher)));
    assertTrue(service.graph(org).capability(twoTeacher, Capability.GRADE));
  }

  @Test
  void cannotPretendToRemoveAnInheritedMember() {
    service.nodeMembership(org, admin, manager, classOne, member, true);
    assertThrows(
        DomainException.class,
        () -> service.appointment(org, admin, manager, oneTeacher, member, false));
    assertTrue(service.graph(org).inheritedMember(member, oneTeacher));
  }

  @Test
  void descendantPopulationSupportsMultipleLevels() {
    String sub = service.addNode(org, admin, manager, classOne, "学习小组").id();
    String role = service.addRole(org, admin, manager, sub, oneTeacher, "小组教师").id();
    service.nodeMembership(org, admin, manager, sub, member, true);
    assertTrue(service.graph(org).inheritedMember(member, oneTeacher));
    assertTrue(service.graph(org).inheritedMember(member, role));
    assertFalse(service.graph(org).inheritedMember(member, twoTeacher));
  }

  @Test
  void localIndependentRoleDoesNotMatchByName() {
    String independent = service.addRole(org, admin, manager, classOne, null, "教师").id();
    service.nodeMembership(org, admin, manager, classOne, member, true);
    assertFalse(service.graph(org).held(member).stream().anyMatch(r -> r.id().equals(independent)));
  }

  @Test
  void removalCannotRestoreAnUnownedHigherSpacePermission() {
    service.configureSpace(org, admin, manager, teacher, space, 3);
    service.configureSpace(org, admin, manager, oneTeacher, space, 0);
    service.nodeMembership(org, admin, manager, classOne, member, true);
    String local = service.addRole(org, admin, manager, classOne, null, "低权限管理").id();
    service.configure(org, admin, manager, local, Capability.LEVEL_MANAGE, true);
    String operator =
        service.createAccount(platform, UUID.randomUUID().toString(), "test-password-123");
    String operatorMember = service.addMember(org, admin, manager, operator, "操作员").id();
    service.appointment(org, admin, manager, local, operatorMember, true);
    assertThrows(
        DomainException.class,
        () -> service.nodeMembership(org, operator, local, classOne, member, false));
    assertTrue(service.graph(org).inheritedMember(member, oneTeacher));
  }

  @Test
  void parentAppointmentCannotIndirectlyGrantUnownedLocalContext() {
    service.appointment(org, admin, manager, teacher, member, false);
    service.nodeMembership(org, admin, manager, classOne, member, true);
    service.configure(org, admin, manager, oneTeacher, Capability.EXAM_ORGANIZE, true);
    String limited = service.addRole(org, admin, manager, root, null, "有限管理").id();
    service.configure(org, admin, manager, limited, Capability.LEVEL_MANAGE, true);
    service.configure(org, admin, manager, limited, Capability.GRADE, true);
    service.configureSpace(org, admin, manager, limited, space, 1);
    String operator =
        service.createAccount(platform, UUID.randomUUID().toString(), "test-password-123");
    String op = service.addMember(org, admin, manager, operator, "操作员").id();
    service.appointment(org, admin, manager, limited, op, true);
    var error =
        assertThrows(
            DomainException.class,
            () -> service.appointment(org, operator, limited, teacher, member, true));
    assertTrue(error.getMessage().contains("间接"));
    assertFalse(service.graph(org).inheritedMember(member, oneTeacher));
  }

  @Autowired org.springframework.jdbc.core.JdbcTemplate sql;

  @Test
  void disabledParentDefinitionStillSuppliesClassification() {
    sql.update("UPDATE org_role SET enabled=FALSE WHERE org_id=? AND id=?", org, teacher);
    service.nodeMembership(org, admin, manager, classOne, member, true);
    assertTrue(service.graph(org).inheritedMember(member, oneTeacher));
    assertFalse(service.graph(org).held(member).stream().anyMatch(r -> r.id().equals(teacher)));
    assertTrue(service.graph(org).held(member).stream().anyMatch(r -> r.id().equals(oneTeacher)));
  }

  @Test
  void rosterViewShowsInheritedSourceWithoutInventingAncestorAppointments() {
    service.nodeMembership(org, admin, manager, classOne, member, true);
    var entry =
        service.identityMembers(org, admin, oneTeacher).stream()
            .filter(m -> m.memberId().equals(member))
            .findFirst()
            .orElseThrow();
    assertTrue(entry.inherited());
    assertFalse(entry.explicit());
    service.appointment(org, admin, manager, teacher, member, false);
    service.appointment(org, admin, manager, oneTeacher, member, true);
    assertFalse(service.graph(org).held(member).stream().anyMatch(r -> r.id().equals(teacher)));
  }
}
