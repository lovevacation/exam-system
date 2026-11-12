"""v0.7 可执行写入／组织场景。只用标准库和 doc 内参考模型。"""
from copy import deepcopy
import json
from pathlib import Path
import unittest

import group_governance_spec as gov
from access_change_model import execute_batch, member_use, group_use


def fixture():
    s = json.loads((Path(__file__).resolve().parents[1] / 'model/人员组权限用例.json').read_text())['state']
    s['revision'] = 1
    s['spaces'] = {'S': {'org': 'O', 'active': True}, 'S2': {'org': 'O', 'active': True},
                   'SX': {'org': 'O2', 'active': True}}
    s['actions'] = {'CAPABILITY': {'PRACTICE', 'ASSEMBLE'}, 'SPACE': {'READ', 'EDIT'}}
    s['capability_entries'] = {('G', 'PRACTICE'): ('NONE', True)}
    s['space_entries'] = {('G', 'S', 'READ'): ('NONE', True)}
    return s


def change(kind='SPACE', group='C1', appointment='aG', **extra):
    c = {'kind': kind, 'group': group, 'appointment': appointment, 'operation': 'PUT',
         'action': 'READ' if kind == 'SPACE' else 'PRACTICE', 'effect': 'ALLOW', 'admin_manage': False}
    if kind == 'SPACE':
        c['space'] = 'S'
    c.update(extra)
    return c


def request(*changes, actor='dean', revision=1):
    return {'org': 'O', 'actor': actor, 'expected_revision': revision, 'changes': list(changes)}


def row_key(kind, group):
    return (group, 'S', 'READ') if kind == 'SPACE' else (group, 'PRACTICE')


def table(kind):
    return 'space_entries' if kind == 'SPACE' else 'capability_entries'


def use(s, kind, person='person'):
    return member_use(s, kind, person, 'O', 'READ' if kind == 'SPACE' else 'PRACTICE', 'S' if kind == 'SPACE' else None)


class AccessWrites(unittest.TestCase):
    def reject(self, s, r, error=PermissionError):
        before = deepcopy(s)
        with self.assertRaises(error):
            execute_batch(s, r)
        self.assertEqual(s, before, '拒绝不能修改输入或留下部分授权')

    def test_closed_source_can_grant_child_directly(self):
        for kind in ('SPACE', 'CAPABILITY'):
            with self.subTest(kind=kind):
                s = fixture(); before = deepcopy(s)
                after = execute_batch(s, request(change(kind)))
                self.assertTrue(use(after, kind))
                self.assertEqual(after[table(kind)][row_key(kind, 'G')], ('NONE', True))
                self.assertEqual(s, before)
                self.assertEqual(after['revision'], 2)

    def test_self_restore(self):
        for kind in ('SPACE', 'CAPABILITY'):
            with self.subTest(kind=kind):
                after = execute_batch(fixture(), request(change(kind, 'G', admin_manage=True)))
                self.assertTrue(use(after, kind))

    def test_inherited_manage_is_not_local_manage(self):
        for kind in ('SPACE', 'CAPABILITY'):
            with self.subTest(kind=kind):
                s = fixture()
                next(a for a in s['appointments'] if a['id'] == 'aC1')['operations'] += ['CONFIGURE_RESOURCE_ACCESS', 'CONFIGURE_GROUP_CAPABILITY']
                self.reject(s, request(change(kind, 'K', 'aC1'), actor='teacher'))

    def test_explicit_inherit_with_local_manage_can_grant(self):
        for kind in ('SPACE', 'CAPABILITY'):
            with self.subTest(kind=kind):
                s = fixture();s[table(kind)][row_key(kind, 'C1')] = ('INHERIT_GROUP', True)
                next(a for a in s['appointments'] if a['id'] == 'aC1')['operations'] += ['CONFIGURE_RESOURCE_ACCESS', 'CONFIGURE_GROUP_CAPABILITY']
                after = execute_batch(s, request(change(kind, 'K', 'aC1'), actor='teacher'))
                self.assertTrue(use(after, kind))

    def test_bool_without_duty_does_not_authorize(self):
        for kind in ('SPACE', 'CAPABILITY'):
            with self.subTest(kind=kind):
                s = fixture();s[table(kind)][row_key(kind, 'C1')] = ('ALLOW', True)
                self.reject(s, request(change(kind, 'K', 'aC1'), actor='teacher'))

    def test_personal_allow_does_not_authorize_configuration(self):
        for kind in ('SPACE', 'CAPABILITY'):
            with self.subTest(kind=kind):
                s = fixture();s['memberships']['teacher'] = ['G', 'C2']
                s[table(kind)][row_key(kind, 'C2')] = ('ALLOW', False)
                next(a for a in s['appointments'] if a['id'] == 'aC1')['operations'] += ['CONFIGURE_RESOURCE_ACCESS', 'CONFIGURE_GROUP_CAPABILITY']
                self.assertTrue(use(s, kind, 'teacher'))
                self.reject(s, request(change(kind, 'K', 'aC1'), actor='teacher'))

    def test_wrong_kind_duty_rejected(self):
        for kind, other in [('SPACE', 'CONFIGURE_GROUP_CAPABILITY'), ('CAPABILITY', 'CONFIGURE_RESOURCE_ACCESS')]:
            with self.subTest(kind=kind):
                s = fixture();s['appointments'][0]['operations'] = [other]
                self.reject(s, request(change(kind)))

    def test_scope_and_duty_cannot_be_spliced(self):
        s = fixture();s['space_entries'][('C1', 'S', 'READ')] = ('NONE', True)
        next(a for a in s['appointments'] if a['id'] == 'sC1')['operations'] = ['CONFIGURE_RESOURCE_ACCESS']
        self.reject(s, request(change(group='C2', appointment='sC1'), actor='split'))
        self.reject(s, request(change(group='C2', appointment='sC2'), actor='split'))

    def test_other_space_or_action_not_authorized(self):
        self.reject(fixture(), request(change(space='S2')))
        self.reject(fixture(), request(change(action='EDIT')))
        self.reject(fixture(), request(change(action='UNKNOWN')))

    def test_cross_org_and_inactive_space_rejected(self):
        self.reject(fixture(), request(change(group='X')))
        self.reject(fixture(), request(change(space='SX')))
        s = fixture();s['spaces']['S']['active'] = False
        self.reject(s, request(change()))

    def test_foreign_or_ended_appointment_rejected(self):
        self.reject(fixture(), request(change(), actor='teacher'))
        s = fixture();s['appointments'][0]['active'] = False
        self.reject(s, request(change()))

    def test_manage_can_be_delegated_without_use(self):
        for kind in ('SPACE', 'CAPABILITY'):
            with self.subTest(kind=kind):
                after = execute_batch(fixture(), request(change(kind, effect='NONE', admin_manage=True)))
                self.assertFalse(use(after, kind))
                self.assertEqual(after[table(kind)][row_key(kind, 'C1')], ('NONE', True))

    def test_deleting_deny_restores_use_but_removes_manage(self):
        for kind in ('SPACE', 'CAPABILITY'):
            for initial in ('NONE', 'INHERIT_GROUP'):
                with self.subTest(kind=kind, initial=initial):
                    s = fixture();s['memberships']['person'].remove('C2')
                    s[table(kind)][row_key(kind, 'G')] = ('ALLOW', True)
                    s[table(kind)][row_key(kind, 'C1')] = (initial, True)
                    self.assertEqual(use(s, kind), initial == 'INHERIT_GROUP')
                    after = execute_batch(s, request(change(kind, operation='DELETE')))
                    self.assertTrue(use(after, kind))
                    self.assertNotIn(row_key(kind, 'C1'), after[table(kind)])

    def test_delete_without_management_rejected(self):
        self.reject(fixture(), request(change(appointment='aC1', operation='DELETE'), actor='teacher'))

    def test_parent_can_override_child_manage_false(self):
        s = fixture();s['space_entries'][('C1', 'S', 'READ')] = ('NONE', False)
        after = execute_batch(s, request(change()))
        self.assertTrue(use(after, 'SPACE'))

    def test_batch_failure_has_no_partial_effect(self):
        self.reject(fixture(), request(change(), change('CAPABILITY', action='ASSEMBLE')))

    def test_batch_cannot_bootstrap_new_local_management(self):
        s = fixture();s['appointments'].append({'id':'deanC1','holder':'dean','group':'C1','org':'O',
                                               'operations':['CONFIGURE_RESOURCE_ACCESS'],'root':False,'active':True})
        self.reject(s, request(change(admin_manage=True), change(group='K', appointment='deanC1')))

    def test_multiple_changes_with_existing_proof_succeed(self):
        after = execute_batch(fixture(), request(change(admin_manage=True), change(group='K'), change('CAPABILITY')))
        self.assertTrue(use(after, 'SPACE'));self.assertTrue(use(after, 'CAPABILITY'))

    def test_duplicate_key_and_stale_revision_rejected(self):
        self.reject(fixture(), request(change(), change(effect='NONE')), ValueError)
        after = execute_batch(fixture(), request(change()))
        self.reject(after, request(change()), ValueError)

    def test_self_revoke_requires_other_basis_to_restore(self):
        s = execute_batch(fixture(), request(change(group='G', effect='NONE', admin_manage=False)))
        self.reject(s, request(change(group='G', admin_manage=True), revision=2))

    def test_parent_revocation_preserves_independent_child_grant(self):
        s = execute_batch(fixture(), request(change(admin_manage=True)))
        after = execute_batch(s, request(change(group='G', effect='NONE', admin_manage=False), revision=2))
        self.assertTrue(use(after, 'SPACE'))
        self.assertEqual(after['space_entries'][('C1', 'S', 'READ')], ('ALLOW', True))

    def test_actor_membership_is_not_required_for_management(self):
        s = fixture();self.assertFalse(use(s, 'SPACE', 'dean'))
        after = execute_batch(s, request(change()))
        self.assertFalse(use(after, 'SPACE', 'dean'))

    def test_member_manager_can_enable_own_group_and_gain_use(self):
        s = fixture()
        s['memberships']['dean'] = ['G']
        self.assertFalse(use(s, 'SPACE', 'dean'))
        after = execute_batch(s, request(change(group='G', admin_manage=True)))
        self.assertTrue(use(after, 'SPACE', 'dean'))
        self.assertEqual(after['memberships'], s['memberships'])

    def test_independent_branch_allow_survives_local_none(self):
        s = fixture();s['space_entries'][('C1', 'S', 'READ')] = ('NONE', False)
        s['space_entries'][('C2', 'S', 'READ')] = ('ALLOW', False)
        self.assertTrue(use(s, 'SPACE'))

    def test_removing_restricted_subgroup_can_increase_use(self):
        s = fixture();s['space_entries'][('C1', 'S', 'READ')] = ('ALLOW', False)
        s['space_entries'][('K', 'S', 'READ')] = ('NONE', False)
        self.assertFalse(use(s, 'SPACE'))
        after = gov.execute({'actor':'dean','org':'O','operation':gov.ALLOCATE,'group':'K','member':'person','mode':'REMOVE'}, s)
        self.assertTrue(use(after, 'SPACE'))


class PeopleScenarios(unittest.TestCase):
    def new(self, **extra):
        c = {'actor':'teacher','org':'O','operation':gov.ADMIN,'group':'L',
             'mode':'NEW','appointment':'new-admin','member':'person','new_operations':[gov.CREATE]}
        c.update(extra);return c

    def test_existing_manager_may_join_managed_group(self):
        s = fixture();s['space_entries'][('L', 'S', 'READ')] = ('ALLOW', False)
        self.assertFalse(use(s, 'SPACE'))
        after = gov.execute({'actor':'dean','org':'O','operation':gov.ALLOCATE,'group':'L','member':'person','mode':'ADD'}, s)
        self.assertTrue(use(after, 'SPACE'))
        self.assertTrue(next(a for a in after['appointments'] if a['id']=='pL')['active'])
        self.assertNotIn('L', s['memberships']['person'])

    def test_local_member_can_become_own_group_manager(self):
        s = fixture();after = gov.execute(self.new(group='K'), s)
        self.assertEqual(after['memberships'], s['memberships'])
        self.assertFalse(use(after, 'SPACE'))

    def test_existing_local_admin_is_candidate_without_membership(self):
        after = gov.execute(self.new(member='assistant'), fixture())
        self.assertEqual(after['appointments'][-1]['holder'], 'assistant')
        self.assertNotIn('assistant', after['memberships'])

    def test_sibling_teacher_requires_common_superior(self):
        s = fixture()  # stranger 属于 C2（可对应兄弟教师组），不是 C1 的成员／管理员。
        with self.assertRaises(PermissionError):gov.execute(self.new(member='stranger'), s)
        after = gov.execute(self.new(actor='dean', member='stranger'), s)
        self.assertEqual(after['appointments'][-1]['holder'], 'stranger')
        self.assertEqual(after['memberships']['stranger'], ['G','C2'])

    def test_foreign_candidate_not_imported_by_identifier(self):
        with self.assertRaises(PermissionError):gov.execute(self.new(member='outsider'), fixture())

    def test_appointment_cannot_grant_missing_operations(self):
        with self.assertRaises(PermissionError):gov.execute(self.new(new_operations=[gov.MOVE]), fixture())

    def test_peer_root_creation_still_requires_strict_superior(self):
        with self.assertRaises(PermissionError):gov.execute(self.new(group='C1', new_root=True), fixture())
        after = gov.execute(self.new(actor='dean', group='C1', new_root=True), fixture())
        self.assertTrue(after['appointments'][-1]['root'])

    def test_root_protection_survives_membership_overlap(self):
        s = fixture();s['memberships']['peer'] = ['G','C1']
        with self.assertRaises(PermissionError):gov.execute({'actor':'teacher','org':'O','operation':gov.ADMIN,'group':'C1','appointment':'aPeer','mode':'END'}, s)

    def test_ending_appointment_preserves_membership_and_use(self):
        s = fixture();s['memberships']['person'].append('L');s['space_entries'][('L','S','READ')] = ('ALLOW',False)
        after = gov.execute({'actor':'teacher','org':'O','operation':gov.ADMIN,'group':'L','appointment':'pL','mode':'END'},s)
        self.assertIn('L',after['memberships']['person']);self.assertTrue(use(after,'SPACE'))

    def test_clear_subtree_removes_overlapping_members_and_appointments(self):
        s = fixture();s['memberships']['person'].append('L')
        after = gov.execute({'actor':'dean','org':'O','operation':gov.ALLOCATE,'group':'C1','member':'person','mode':'REMOVE'},s)
        self.assertNotIn('L',after['memberships']['person'])
        self.assertFalse(next(a for a in after['appointments'] if a['id']=='pL')['active'])
        self.assertTrue(next(a for a in after['appointments'] if a['id']=='pQ')['active'])

    def test_member_without_appointment_cannot_manage(self):
        self.assertFalse(gov.decide({'actor':'stranger','org':'O','operation':gov.CREATE,'group':'C2'},fixture()))

    def test_candidate_scope_does_not_expand_via_unrelated_appointment(self):
        s = fixture()
        s['appointments'].append({'id':'teacherT','holder':'teacher','group':'T','org':'O','operations':[gov.ADMIN], 'root':False,'active':True})
        with self.assertRaises(PermissionError):gov.execute(self.new(member='outsider'),s)

    def test_transfer_has_complete_valid_post_state(self):
        s=fixture()
        after=gov.execute({'actor':'dean','org':'O','operation':gov.ALLOCATE,'group':'C1','destination':'C2','member':'person','mode':'TRANSFER'},s)
        self.assertEqual(set(after['memberships']['person']),{'G','C2','T'})
        self.assertFalse(next(a for a in after['appointments'] if a['id']=='pV')['active'])
        self.assertTrue(next(a for a in after['appointments'] if a['id']=='pQ')['active'])


if __name__ == '__main__':
    unittest.main(verbosity=2)
