"""v0.8 finite authorization model and scenarios; no application or write API.

Run: PYTHONDONTWRITEBYTECODE=1 python3 doc/verification/identity_v08_spec.py
"""
from dataclasses import dataclass, field, replace
from itertools import product
import unittest


TREE = {'school': None, 'grade': 'school', 'a': 'grade', 'b': 'grade',
        'other': 'school', 'c': 'other'}
GENERAL = {'QUESTION_MAINTAIN', 'PAPER_ASSEMBLE', 'GRADE', 'SELF_LEARN'}
CONTEXT = {'EXAM_ORGANIZE', 'LEVEL_MANAGE'}


def within(node, root):
    while node is not None:
        if node == root:
            return True
        node = TREE[node]
    return False


@dataclass
class Identity:
    node: str
    parent: str | None = None
    enabled: bool = True
    general: dict = field(default_factory=dict)
    spaces: dict = field(default_factory=dict)  # 0 NONE, 1 READ, 2 MAINTAIN, 3 MANAGE
    context: dict = field(default_factory=dict)


class Model:
    def __init__(self, identities):
        self.ids = identities
        for key, identity in identities.items():
            if identity.node not in TREE:
                raise ValueError('unknown context')
            if not set(identity.general) <= GENERAL or not set(identity.context) <= CONTEXT:
                raise ValueError('permission category mismatch')
            if any(type(v) is not bool for v in (*identity.general.values(), *identity.context.values())):
                raise ValueError('invalid capability value')
            if any(type(v) is not int or v not in range(4) for v in identity.spaces.values()):
                raise ValueError('invalid space level')
            self.chain(key)  # validate whole definition graph before any ALLOW

    def chain(self, key):
        seen = []
        while key is not None:
            if key in seen or key not in self.ids:
                raise ValueError('invalid identity reference')
            seen.append(key)
            identity = self.ids[key]
            if identity.parent is not None:
                if identity.parent not in self.ids or not within(identity.node, self.ids[identity.parent].node):
                    raise ValueError('parent must belong to same or ancestor context')
            key = identity.parent
        return seen

    def branches(self, memberships):
        if not set(memberships) <= self.ids.keys():
            raise ValueError('unknown appointment')
        active = {k for k in memberships if self.ids[k].enabled}
        return {k for k in active if not any(k != other and k in self.chain(other) for other in active)}

    def resolve(self, leaf, table, key, default):
        for source in self.chain(leaf):
            entries = getattr(self.ids[source], table)
            if key in entries:
                return entries[key]
        return default

    def capability(self, memberships, key):
        if key not in GENERAL:
            return False
        return any(self.resolve(leaf, 'general', key, False) for leaf in self.branches(memberships))

    def level(self, memberships, space):
        return max((self.resolve(leaf, 'spaces', space, 0) for leaf in self.branches(memberships)), default=0)

    def context_allowed(self, memberships, key, entry, targets=()):
        self.branches(memberships)  # validate appointments, but don't suppress independent context entries
        if key not in CONTEXT or entry not in TREE or any(t not in TREE for t in targets):
            return False
        return any(self.ids[k].enabled and self.ids[k].node == entry
                   and self.ids[k].context.get(key, False)
                   and all(within(t, entry) and (key != 'LEVEL_MANAGE' or t != entry)
                           for t in targets) for k in memberships)

    def management_scope_allowed(self, memberships, entry, operation, target, destination=None):
        """Only context/target boundary, NOT complete permission to mutate configuration.

        CREATE_CHILD target is its parent; SET_APPOINTMENT may target the context
        group itself. Structural/permission changes require a strict descendant.
        Candidate/grant/resource authority and transactional checks remain separate.
        """
        if not self.context_allowed(memberships, 'LEVEL_MANAGE', entry):
            return False
        if target not in TREE:
            return False
        if operation == 'CREATE_CHILD':
            return destination is None and within(target, entry)
        if operation == 'SET_APPOINTMENT':
            return destination is None and within(target, entry)
        if operation not in {'DELETE_GROUP', 'SET_GROUP_PERMISSION', 'SET_IDENTITY',
                             'MOVE_GROUP'}:
            return False
        if target == entry or not within(target, entry):
            return False
        if operation == 'MOVE_GROUP':
            return (destination in TREE and within(destination, entry)
                    and not within(destination, target))
        return destination is None


def fixture():
    return {
        'g': Identity('grade', general={'PAPER_ASSEMBLE': True, 'GRADE': True},
                      spaces={'shared': 2}, context={'EXAM_ORGANIZE': True}),
        'a': Identity('a', 'g', spaces={'shared': 0, 'a_notes': 2},
                      context={'EXAM_ORGANIZE': True}),
        'b': Identity('b', 'g', spaces={'shared': 1}),
        'fresh': Identity('a'),
    }


class IdentityV08Tests(unittest.TestCase):
    def setUp(self):
        self.ids = fixture()

    def model(self):
        return Model(self.ids)

    def test_vertical_none_replaces_parent_allow(self):
        self.assertEqual(self.model().level({'a'}, 'shared'), 0)

    def test_vertical_read_replaces_parent_maintain(self):
        self.assertEqual(self.model().level({'b'}, 'shared'), 1)

    def test_ancestor_membership_does_not_bypass_child_override(self):
        self.assertEqual(self.model().level({'g', 'a'}, 'shared'), 0)

    def test_cross_branch_none_is_not_global_deny(self):
        self.assertEqual(self.model().level({'a', 'b'}, 'shared'), 1)

    def test_cross_branch_uses_highest_level(self):
        self.ids['fresh'].spaces['shared'] = 3
        self.assertEqual(self.model().level({'a', 'fresh'}, 'shared'), 3)

    def test_general_permission_override_and_union(self):
        self.ids['a'].general['GRADE'] = False
        self.assertFalse(self.model().capability({'a'}, 'GRADE'))
        self.assertTrue(self.model().capability({'a', 'b'}, 'GRADE'))

    def test_local_increment_does_not_leak_up_or_sideways(self):
        self.assertEqual(self.model().level({'a'}, 'a_notes'), 2)
        self.assertEqual(self.model().level({'g', 'b'}, 'a_notes'), 0)

    def test_missing_item_inherits_without_copy(self):
        self.assertTrue(self.model().capability({'a'}, 'PAPER_ASSEMBLE'))
        self.ids['g'].general['PAPER_ASSEMBLE'] = False
        self.assertFalse(self.model().capability({'a'}, 'PAPER_ASSEMBLE'))
        self.assertEqual(self.ids['a'].general, {})

    def test_parent_change_does_not_replace_explicit_child(self):
        self.ids['g'].spaces['shared'] = 3
        self.assertEqual(self.model().level({'b'}, 'shared'), 1)

    def test_parent_close_is_not_global_revocation(self):
        self.ids['g'].spaces['shared'] = 0
        self.assertEqual(self.model().level({'b'}, 'shared'), 1)

    def test_deleting_override_can_increase_access(self):
        self.assertEqual(self.model().level({'a'}, 'shared'), 0)
        del self.ids['a'].spaces['shared']
        self.assertEqual(self.model().level({'a'}, 'shared'), 2)

    def test_removing_child_can_restore_explicit_ancestor(self):
        self.assertEqual(self.model().level({'g', 'a'}, 'shared'), 0)
        self.assertEqual(self.model().level({'g'}, 'shared'), 2)

    def test_removing_only_child_does_not_create_ancestor(self):
        self.assertEqual(self.model().level(set(), 'shared'), 0)
        self.assertFalse(self.model().context_allowed(set(), 'EXAM_ORGANIZE', 'grade'))

    def test_disabling_child_can_restore_explicit_ancestor(self):
        self.ids['a'].enabled = False
        self.assertEqual(self.model().level({'g', 'a'}, 'shared'), 2)

    def test_disabled_parent_definition_is_still_inheritable(self):
        self.ids['g'].enabled = False
        self.assertTrue(self.model().capability({'b'}, 'GRADE'))
        self.assertFalse(self.model().context_allowed({'g'}, 'EXAM_ORGANIZE', 'grade'))

    def test_context_permission_does_not_inherit(self):
        self.assertFalse(self.model().context_allowed({'b'}, 'EXAM_ORGANIZE', 'b'))

    def test_local_context_does_not_require_parent_appointment(self):
        self.assertTrue(self.model().context_allowed({'a'}, 'EXAM_ORGANIZE', 'a', ['a']))
        self.assertFalse(self.model().context_allowed({'a'}, 'EXAM_ORGANIZE', 'grade'))

    def test_two_class_entries_do_not_make_grade_permission(self):
        self.ids['b'].context['EXAM_ORGANIZE'] = True
        self.assertFalse(self.model().context_allowed({'a', 'b'}, 'EXAM_ORGANIZE', 'grade'))
        self.assertFalse(self.model().context_allowed({'a', 'b'}, 'EXAM_ORGANIZE', 'a', ['a', 'b']))

    def test_explicit_grade_context_still_works_at_grade_entry(self):
        self.assertTrue(self.model().context_allowed({'g', 'a'}, 'EXAM_ORGANIZE', 'grade', ['a', 'b']))
        self.assertFalse(self.model().context_allowed({'g'}, 'EXAM_ORGANIZE', 'grade', ['c']))

    def test_new_identity_has_no_automatic_permissions(self):
        self.assertEqual(self.model().level({'fresh'}, 'shared'), 0)
        self.assertFalse(self.model().capability({'fresh'}, 'GRADE'))

    def test_management_does_not_supply_business_or_resource_use(self):
        self.ids['fresh'].context['LEVEL_MANAGE'] = True
        m = self.model()
        self.assertTrue(m.context_allowed({'fresh'}, 'LEVEL_MANAGE', 'a'))
        self.assertFalse(m.context_allowed({'fresh'}, 'EXAM_ORGANIZE', 'a'))
        self.assertEqual(m.level({'fresh'}, 'shared'), 0)

    def test_cycles_and_wrong_parent_scope_rejected(self):
        for parent in ('a', 'missing'):
            with self.subTest(parent=parent):
                ids = fixture(); ids['g'].parent = parent
                with self.assertRaises(ValueError): Model(ids)
        self.ids['b'].parent = 'a'
        with self.assertRaises(ValueError): self.model()

    def test_same_context_reference_cycle_rejected(self):
        self.ids['a'].parent = 'fresh'
        self.ids['fresh'].parent = 'a'
        with self.assertRaises(ValueError): self.model()

    def test_invalid_categories_values_and_appointments_rejected(self):
        for bad in (-1, 4, True):
            ids = fixture(); ids['a'].spaces['shared'] = bad
            with self.assertRaises(ValueError): Model(ids)
        self.ids['a'].general['EXAM_ORGANIZE'] = True
        with self.assertRaises(ValueError): self.model()
        with self.assertRaises(ValueError): Model(fixture()).level({'missing'}, 'shared')

    def test_all_space_override_combinations(self):
        # Independent truth table for 4 parent levels x 5 states per child = 100.
        for parent, left, right in product(range(4), (None, 0, 1, 2, 3), (None, 0, 1, 2, 3)):
            ids = fixture(); ids['g'].spaces = {'shared': parent}
            ids['a'].spaces = {} if left is None else {'shared': left}
            ids['b'].spaces = {} if right is None else {'shared': right}
            a = parent if left is None else left
            b = parent if right is None else right
            with self.subTest(parent=parent, left=left, right=right):
                m = Model(ids)
                self.assertEqual(m.level({'g', 'a'}, 'shared'), a)
                self.assertEqual(m.level({'a', 'b'}, 'shared'), max(a, b))

    def test_group_delete_targets_descendant_not_context_root(self):
        self.ids['g'].context['LEVEL_MANAGE'] = True
        m = self.model()
        self.assertFalse(m.management_scope_allowed({'g'}, 'grade', 'DELETE_GROUP', 'grade'))
        self.assertTrue(m.management_scope_allowed({'g'}, 'grade', 'DELETE_GROUP', 'a'))

    def test_configuration_cannot_change_own_group(self):
        self.ids['g'].context['LEVEL_MANAGE'] = True
        m = self.model()
        for action in ('SET_GROUP_PERMISSION', 'SET_IDENTITY'):
            with self.subTest(action=action):
                self.assertFalse(m.management_scope_allowed({'g'}, 'grade', action, 'grade'))
                self.assertTrue(m.management_scope_allowed({'g'}, 'grade', action, 'b'))

    def test_appointments_can_target_own_group_and_children(self):
        self.ids['g'].context['LEVEL_MANAGE'] = True
        m = self.model()
        for target in ('grade', 'a', 'b'):
            self.assertTrue(m.management_scope_allowed({'g'}, 'grade', 'SET_APPOINTMENT', target))

    def test_local_appointment_does_not_allow_ancestor_or_sibling_appointments(self):
        self.ids['g'].context['LEVEL_MANAGE'] = True
        for target in ('school', 'other', 'c'):
            self.assertFalse(self.model().management_scope_allowed({'g'}, 'grade', 'SET_APPOINTMENT', target))

    def test_local_appointment_still_requires_local_management(self):
        self.ids['g'].context['LEVEL_MANAGE'] = True
        self.assertFalse(self.model().management_scope_allowed({'a'}, 'a', 'SET_APPOINTMENT', 'a'))
        self.ids['a'].context['LEVEL_MANAGE'] = True
        self.assertTrue(self.model().management_scope_allowed({'a'}, 'a', 'SET_APPOINTMENT', 'a'))

    def test_group_management_cannot_reach_ancestor_or_sibling(self):
        self.ids['g'].context['LEVEL_MANAGE'] = True
        for target in ('school', 'other', 'c'):
            self.assertFalse(self.model().management_scope_allowed({'g'}, 'grade', 'DELETE_GROUP', target))

    def test_create_child_uses_parent_context_without_authorizing_root_change(self):
        self.ids['g'].context['LEVEL_MANAGE'] = True
        m = self.model()
        self.assertTrue(m.management_scope_allowed({'g'}, 'grade', 'CREATE_CHILD', 'grade'))
        self.assertTrue(m.management_scope_allowed({'g'}, 'grade', 'CREATE_CHILD', 'a'))
        self.assertFalse(m.management_scope_allowed({'g'}, 'grade', 'CREATE_CHILD', 'school'))
        self.assertFalse(m.management_scope_allowed({'g'}, 'grade', 'UNRECOGNIZED', 'a'))

    def test_move_checks_both_ends_and_protects_root(self):
        self.ids['g'].context['LEVEL_MANAGE'] = True
        m = self.model()
        self.assertTrue(m.management_scope_allowed({'g'}, 'grade', 'MOVE_GROUP', 'a', 'b'))
        self.assertFalse(m.management_scope_allowed({'g'}, 'grade', 'MOVE_GROUP', 'a', 'other'))
        self.assertFalse(m.management_scope_allowed({'g'}, 'grade', 'MOVE_GROUP', 'grade', 'a'))
        self.assertFalse(m.management_scope_allowed({'g'}, 'grade', 'MOVE_GROUP', 'a', 'a'))

    def test_management_targets_do_not_bypass_root_protection_in_batch(self):
        self.ids['g'].context['LEVEL_MANAGE'] = True
        m = self.model()
        self.assertTrue(m.context_allowed({'g'}, 'LEVEL_MANAGE', 'grade', ['a', 'b']))
        self.assertFalse(m.context_allowed({'g'}, 'LEVEL_MANAGE', 'grade', ['a', 'grade']))

    def test_management_package_does_not_inherit_to_child_context(self):
        self.ids['g'].context['LEVEL_MANAGE'] = True
        self.assertFalse(self.model().management_scope_allowed({'a'}, 'a', 'CREATE_CHILD', 'a'))

    def test_superior_context_can_change_grade_but_grade_cannot_self_authorize(self):
        self.ids['school_admin'] = Identity('school', context={'LEVEL_MANAGE': True})
        self.assertTrue(self.model().management_scope_allowed(
            {'school_admin'}, 'school', 'SET_GROUP_PERMISSION', 'grade'))
        self.assertFalse(self.model().management_scope_allowed(
            {'school_admin'}, 'grade', 'SET_GROUP_PERMISSION', 'grade'))


if __name__ == '__main__':
    unittest.main(verbosity=2)
