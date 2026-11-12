"""2026-11-12 简化身份方案：非上下文继承、本层上下文显式配置。

独立有限模型，不复用上一版最具体分支覆盖算法，不是应用实现。
任职是显式记录；同人独立兼任并存为本轮验证假设，非继承产生。
"""
from dataclasses import dataclass, replace
from itertools import combinations
import unittest


PARENT = {'school': None, 'grade': 'school', 'a': 'grade', 'b': 'grade',
          'other': 'school', 'c': 'other'}
LEVEL = {'read': 1, 'maintain': 2, 'manage': 3}


def inside(node, root):
    while node is not None:
        if node == root:
            return True
        node = PARENT[node]
    return False


@dataclass(frozen=True)
class Identity:
    node: str
    parent: str | None = None
    general: frozenset = frozenset()
    spaces: tuple = ()
    context: frozenset = frozenset()
    enabled: bool = True


def fixture():
    return {
        'grade_teacher': Identity('grade', general=frozenset({'assemble', 'grade'}),
            spaces=(('shared', 'read'),), context=frozenset({'exam'})),
        'a_teacher': Identity('a', 'grade_teacher', spaces=(('a_space', 'maintain'),),
            context=frozenset({'exam'})),
        'b_teacher': Identity('b', 'grade_teacher'),
        'a_new': Identity('a'),
    }


def chain(ids, key):
    result = []
    while key is not None:
        if key in result:
            raise ValueError('cyclic identity definition')
        result.append(key)
        child = ids[key]
        if child.parent is not None and not inside(child.node, ids[child.parent].node):
            raise ValueError('identity parent outside ancestor scope')
        key = child.parent
    return result


def noncontext(ids, memberships):
    general, spaces = set(), {}
    for key in memberships:
        lineage = chain(ids, key)  # 完整验证后才判定，不能 ALLOW 短路跳过环。
        if not ids[key].enabled:
            continue
        for source in lineage:
            definition = ids[source]
            general.update(definition.general)
            for space, level in definition.spaces:
                spaces[space] = max(spaces.get(space, 0), LEVEL[level])
    return general, spaces


def read_space(ids, memberships, space, action='read'):
    return noncontext(ids, memberships)[1].get(space, 0) >= LEVEL[action]


def context_allowed(ids, memberships, action, entry, targets=()):
    for key in memberships:
        chain(ids, key)
    return any(ids[key].enabled and ids[key].node == entry
               and action in ids[key].context
               and all(inside(target, entry) for target in targets)
               for key in memberships)


class ContextLocalIdentityTests(unittest.TestCase):
    def setUp(self):
        self.ids = fixture()

    def test_shared_space_keeps_original_object(self):
        self.assertTrue(read_space(self.ids, {'a_teacher'}, 'shared'))
        self.assertFalse(read_space(self.ids, {'a_teacher'}, 'unknown'))

    def test_logical_source_change_propagates(self):
        self.ids['grade_teacher'] = replace(self.ids['grade_teacher'], spaces=(('new', 'read'),))
        self.assertFalse(read_space(self.ids, {'a_teacher'}, 'shared'))
        self.assertTrue(read_space(self.ids, {'a_teacher'}, 'new'))
        self.assertEqual(self.ids['a_teacher'].spaces, (('a_space', 'maintain'),))

    def test_increment_does_not_flow_up_or_sideways(self):
        self.assertTrue(read_space(self.ids, {'a_teacher'}, 'a_space', 'maintain'))
        for identity in ('grade_teacher', 'b_teacher'):
            self.assertFalse(read_space(self.ids, {identity}, 'a_space'))

    def test_noncontext_capabilities_inherit(self):
        self.assertEqual(noncontext(self.ids, {'b_teacher'})[0], {'assemble', 'grade'})

    def test_parent_context_permission_does_not_inherit(self):
        self.assertFalse(context_allowed(self.ids, {'b_teacher'}, 'exam', 'b', ('b',)))

    def test_local_context_works_without_parent_appointment(self):
        self.assertTrue(context_allowed(self.ids, {'a_teacher'}, 'exam', 'a', ('a',)))
        self.assertFalse(context_allowed(self.ids, {'a_teacher'}, 'exam', 'grade', ('a',)))

    def test_context_does_not_union_other_class(self):
        self.ids['b_teacher'] = replace(self.ids['b_teacher'], context=frozenset({'exam'}))
        memberships = {'a_teacher', 'b_teacher'}
        self.assertFalse(context_allowed(self.ids, memberships, 'exam', 'a', ('a', 'b')))
        self.assertFalse(context_allowed(self.ids, memberships, 'exam', 'grade', ('a', 'b')))
        self.assertTrue(context_allowed(self.ids, memberships, 'exam', 'b', ('b',)))

    def test_grade_entry_can_cover_grade_not_other_grade(self):
        self.assertTrue(context_allowed(self.ids, {'grade_teacher'}, 'exam', 'grade', ('a', 'b')))
        self.assertFalse(context_allowed(self.ids, {'grade_teacher'}, 'exam', 'grade', ('c',)))

    def test_definition_disabled_locally_still_inherits(self):
        self.ids['grade_teacher'] = replace(self.ids['grade_teacher'], enabled=False)
        self.assertTrue(read_space(self.ids, {'a_teacher'}, 'shared'))
        self.assertFalse(context_allowed(self.ids, {'grade_teacher'}, 'exam', 'grade'))

    def test_child_disabled_does_not_manufacture_parent_appointment(self):
        self.ids['a_teacher'] = replace(self.ids['a_teacher'], enabled=False)
        self.assertFalse(read_space(self.ids, {'a_teacher'}, 'shared'))
        self.assertFalse(context_allowed(self.ids, {'a_teacher'}, 'exam', 'grade'))

    def test_explicit_dual_appointments_remain_independent(self):
        memberships = {'grade_teacher', 'a_teacher'}
        self.assertTrue(context_allowed(self.ids, memberships, 'exam', 'grade', ('b',)))
        self.assertTrue(context_allowed(self.ids, memberships, 'exam', 'a', ('a',)))

    def test_new_identity_does_not_inherit_by_location_or_name(self):
        self.assertFalse(read_space(self.ids, {'a_new'}, 'shared'))
        self.assertEqual(noncontext(self.ids, {'a_new'})[0], set())

    def test_parent_grant_removed_child_increment_survives(self):
        self.ids['grade_teacher'] = replace(self.ids['grade_teacher'], spaces=())
        self.assertFalse(read_space(self.ids, {'a_teacher'}, 'shared'))
        self.assertTrue(read_space(self.ids, {'a_teacher'}, 'a_space', 'maintain'))

    def test_one_source_removal_is_not_global_revoke(self):
        self.ids['a_new'] = replace(self.ids['a_new'], spaces=(('shared', 'read'),))
        self.ids['grade_teacher'] = replace(self.ids['grade_teacher'], spaces=())
        self.assertTrue(read_space(self.ids, {'a_teacher', 'a_new'}, 'shared'))

    def test_omission_cannot_deny_inherited_read(self):
        self.assertEqual(self.ids['b_teacher'].spaces, ())
        self.assertTrue(read_space(self.ids, {'b_teacher'}, 'shared'))

    def test_space_levels_include_lower_levels_only(self):
        self.assertTrue(read_space(self.ids, {'a_teacher'}, 'a_space', 'read'))
        self.assertTrue(read_space(self.ids, {'a_teacher'}, 'a_space', 'maintain'))
        self.assertFalse(read_space(self.ids, {'a_teacher'}, 'a_space', 'manage'))

    def test_parent_manage_would_propagate_management(self):
        self.ids['grade_teacher'] = replace(self.ids['grade_teacher'], spaces=(('shared', 'manage'),))
        self.assertTrue(read_space(self.ids, {'b_teacher'}, 'shared', 'manage'))

    def test_cycles_rejected_before_resource_allow(self):
        self.ids['grade_teacher'] = replace(self.ids['grade_teacher'], parent='a_teacher')
        with self.assertRaises(ValueError):
            read_space(self.ids, {'a_teacher'}, 'shared')

    def test_membership_removal_never_creates_permissions_finite_model(self):
        keys = tuple(self.ids)
        def permissions(memberships):
            general, spaces = noncontext(self.ids, memberships)
            result = {('general', x) for x in general}
            result |= {('space', space, level) for space in spaces for level in LEVEL
                       if read_space(self.ids, memberships, space, level)}
            result |= {('exam', entry, target) for entry in PARENT for target in PARENT
                       if context_allowed(self.ids, memberships, 'exam', entry, (target,))}
            return result
        for size in range(1, len(keys) + 1):
            for selected in combinations(keys, size):
                before = permissions(selected)
                for removed in selected:
                    after = permissions(set(selected) - {removed})
                    with self.subTest(selected=selected, removed=removed):
                        self.assertLessEqual(after, before)


if __name__ == '__main__':
    unittest.main(verbosity=2)
