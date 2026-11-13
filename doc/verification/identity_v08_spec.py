"""v0.8 finite authorization model and scenarios; no application or write API.

Run: PYTHONDONTWRITEBYTECODE=1 python3 doc/verification/identity_v08_spec.py
"""
from dataclasses import dataclass, field, replace
from copy import deepcopy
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

    def management_positions(self, memberships):
        """Explicit active management appointments, unaffected by child resource overrides."""
        return {(key, self.ids[key].node) for key in memberships if key in self.ids
                and self.ids[key].enabled and self.ids[key].context.get('LEVEL_MANAGE', False)}

    def preserves_own_management(self, memberships, proposed, proposed_memberships):
        """Pre/post invariant; other authorization checks still apply separately."""
        return self.management_positions(memberships) <= proposed.management_positions(proposed_memberships)

    def appointment_change_allowed(self, actor, subject, appointments, manager, entry, target, add):
        """Scope/self-removal probe; candidate and bundled role-grant checks not implemented."""
        memberships = appointments.get(actor, set())
        if manager not in memberships or manager not in self.ids or target not in self.ids:
            return False
        if not self.context_allowed({manager}, 'LEVEL_MANAGE', entry):
            return False
        if not within(self.ids[target].node, entry):
            return False
        if not add and target not in appointments.get(subject, set()):
            return False
        after = set(appointments.get(subject, set()))
        if add:
            after.add(target)
        else:
            after.remove(target)
        return actor != subject or self.preserves_own_management(memberships, self, after)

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

        CREATE_CHILD target is its parent; appointments and identity permission
        configuration may target this context. Group deletion/move may not.
        Candidate/grant/resource authority and transactional checks remain separate.
        """
        if not self.context_allowed(memberships, 'LEVEL_MANAGE', entry):
            return False
        if target not in TREE:
            return False
        if operation == 'CREATE_CHILD':
            return destination is None and within(target, entry)
        if operation in {'SET_APPOINTMENT', 'SET_IDENTITY'}:
            return destination is None and within(target, entry)
        if operation not in {'DELETE_GROUP', 'SET_GROUP_STRUCTURE', 'SET_IDENTITY',
                             'MOVE_GROUP'}:
            return False
        if target == entry or not within(target, entry):
            return False
        if operation == 'MOVE_GROUP':
            return (destination in TREE and within(destination, entry)
                    and not within(destination, target))
        return destination is None

    def identity_entry_change_allowed(self, memberships, manager, entry, target, table, key, value):
        """One explicit entry change, checked against the selected manager's prestate.

        value=None removes an override. Does not apply writes or implement batching,
        reference changes, candidate selection, or source revocation workflows.
        """
        if manager not in memberships or manager not in self.ids or target not in self.ids:
            return False
        source = self.ids[manager]
        if not (source.enabled and source.node == entry and source.context.get('LEVEL_MANAGE', False)):
            return False
        if not within(self.ids[target].node, entry):
            return False
        if table == 'general':
            if key not in GENERAL or not self.resolve(manager, 'general', key, False):
                return False
            if value is not None and type(value) is not bool:
                return False
        elif table == 'context':
            if key not in CONTEXT or not source.context.get(key, False):
                return False
            if value is not None and type(value) is not bool:
                return False
        elif table == 'spaces':
            available = self.resolve(manager, 'spaces', key, 0)
            if not available or (value is not None and (type(value) is not int or value not in range(4))):
                return False
        else:
            return False
        after = deepcopy(self.ids)
        entries = getattr(after[target], table)
        if value is None:
            entries.pop(key, None)
        else:
            entries[key] = value
        proposed = Model(after)
        if not self.preserves_own_management(memberships, proposed, memberships):
            return False
        if table == 'spaces':
            return proposed.resolve(target, table, key, 0) <= available
        return True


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

    def test_identity_configuration_can_be_local_but_group_structure_is_protected(self):
        self.ids['g'].context['LEVEL_MANAGE'] = True
        m = self.model()
        self.assertFalse(m.management_scope_allowed({'g'}, 'grade', 'SET_GROUP_STRUCTURE', 'grade'))
        self.assertTrue(m.management_scope_allowed({'g'}, 'grade', 'SET_IDENTITY', 'grade'))
        self.assertTrue(m.management_scope_allowed({'g'}, 'grade', 'SET_IDENTITY', 'b'))

    def test_manager_can_add_owned_permission_to_local_identity(self):
        self.ids['g'].context['LEVEL_MANAGE'] = True
        self.ids['local'] = Identity('grade')
        m = self.model()
        self.assertTrue(m.identity_entry_change_allowed({'g'}, 'g', 'grade', 'local', 'general', 'PAPER_ASSEMBLE', True))
        self.assertEqual(self.ids['local'].general, {})

    def test_manager_can_override_owned_permission(self):
        self.ids['g'].context['LEVEL_MANAGE'] = True
        m = self.model()
        self.assertTrue(m.identity_entry_change_allowed({'g'}, 'g', 'grade', 'a', 'general', 'GRADE', False))

    def test_management_alone_cannot_grant_missing_permission(self):
        self.ids['g'].context['LEVEL_MANAGE'] = True
        self.assertFalse(self.model().identity_entry_change_allowed({'g'}, 'g', 'grade', 'a', 'general', 'SELF_LEARN', True))

    def test_owned_permission_without_management_cannot_configure(self):
        self.assertFalse(self.model().identity_entry_change_allowed({'g'}, 'g', 'grade', 'a', 'general', 'GRADE', True))

    def test_cannot_borrow_permission_from_unrelated_identity(self):
        self.ids['g'].context['LEVEL_MANAGE'] = True
        self.ids['fresh'].general['SELF_LEARN'] = True
        self.assertFalse(self.model().identity_entry_change_allowed({'g', 'fresh'}, 'g', 'grade', 'a', 'general', 'SELF_LEARN', True))

    def test_resource_entry_cannot_exceed_managers_same_space_level(self):
        self.ids['g'].context['LEVEL_MANAGE'] = True
        m = self.model()
        for value in (0, 1, 2):
            self.assertTrue(m.identity_entry_change_allowed({'g'}, 'g', 'grade', 'a', 'spaces', 'shared', value))
        self.assertFalse(m.identity_entry_change_allowed({'g'}, 'g', 'grade', 'a', 'spaces', 'shared', 3))
        self.assertFalse(m.identity_entry_change_allowed({'g'}, 'g', 'grade', 'a', 'spaces', 'secret', 1))

    def test_restoring_inheritance_checks_resulting_resource_level(self):
        self.ids['g'].context['LEVEL_MANAGE'] = True
        self.ids['g'].spaces['shared'] = 1
        self.ids['high'] = Identity('grade', spaces={'shared': 3})
        self.ids['b'].parent = 'high'
        self.ids['b'].spaces['shared'] = 0
        self.assertFalse(self.model().identity_entry_change_allowed({'g'}, 'g', 'grade', 'b', 'spaces', 'shared', None))

    def test_context_grant_requires_manager_owns_that_local_package(self):
        self.ids['g'].context['LEVEL_MANAGE'] = True
        m = self.model()
        self.assertTrue(m.identity_entry_change_allowed({'g'}, 'g', 'grade', 'b', 'context', 'EXAM_ORGANIZE', True))
        del self.ids['g'].context['EXAM_ORGANIZE']
        self.assertFalse(self.model().identity_entry_change_allowed({'g'}, 'g', 'grade', 'b', 'context', 'EXAM_ORGANIZE', True))

    def test_manager_cannot_configure_outside_context_or_without_appointment(self):
        self.ids['g'].context['LEVEL_MANAGE'] = True
        self.ids['outside'] = Identity('other')
        m = self.model()
        self.assertFalse(m.identity_entry_change_allowed({'g'}, 'g', 'grade', 'outside', 'general', 'GRADE', True))
        self.assertFalse(m.identity_entry_change_allowed(set(), 'g', 'grade', 'b', 'general', 'GRADE', True))

    def test_peer_manager_can_be_appointed_and_removed(self):
        self.ids['g'].context['LEVEL_MANAGE'] = True
        self.ids['peer'] = Identity('grade', context={'LEVEL_MANAGE': True})
        m = self.model()
        self.assertTrue(m.appointment_change_allowed('alice', 'bob', {'alice': {'g'}}, 'g', 'grade', 'peer', True))
        self.assertTrue(m.appointment_change_allowed('alice', 'bob', {'alice': {'g'}, 'bob': {'peer'}}, 'g', 'grade', 'peer', False))

    def test_descendant_manager_can_be_appointed_and_removed(self):
        self.ids['g'].context['LEVEL_MANAGE'] = True
        self.ids['a'].context['LEVEL_MANAGE'] = True
        m = self.model()
        appointments = {'alice': {'g'}, 'bob': {'a'}}
        self.assertTrue(m.appointment_change_allowed('alice', 'bob', appointments, 'g', 'grade', 'a', True))
        self.assertTrue(m.appointment_change_allowed('alice', 'bob', appointments, 'g', 'grade', 'a', False))

    def test_same_depth_outside_context_is_not_peer_authority(self):
        self.ids['a'].context['LEVEL_MANAGE'] = True
        self.ids['b'].context['LEVEL_MANAGE'] = True
        self.assertFalse(self.model().appointment_change_allowed('alice', 'bob', {'alice': {'a'}}, 'a', 'a', 'b', True))

    def test_cannot_remove_own_management_appointment(self):
        self.ids['g'].context['LEVEL_MANAGE'] = True
        self.assertFalse(self.model().appointment_change_allowed('alice', 'alice', {'alice': {'g'}}, 'g', 'grade', 'g', False))

    def test_cannot_remove_own_child_management_using_parent_management(self):
        self.ids['g'].context['LEVEL_MANAGE'] = True
        self.ids['a'].context['LEVEL_MANAGE'] = True
        self.assertFalse(self.model().appointment_change_allowed('alice', 'alice', {'alice': {'g', 'a'}}, 'g', 'grade', 'a', False))

    def test_ordinary_identity_removal_is_not_management_resignation(self):
        self.ids['g'].context['LEVEL_MANAGE'] = True
        self.assertTrue(self.model().appointment_change_allowed('alice', 'alice', {'alice': {'g', 'a'}}, 'g', 'grade', 'a', False))

    def test_cannot_disable_or_delete_own_management_permission(self):
        self.ids['g'].context['LEVEL_MANAGE'] = True
        for value in (False, None):
            self.assertFalse(self.model().identity_entry_change_allowed({'g'}, 'g', 'grade', 'g', 'context', 'LEVEL_MANAGE', value))

    def test_shared_identity_change_cannot_be_used_to_resign(self):
        self.ids['g'].context['LEVEL_MANAGE'] = True
        self.ids['peer'] = Identity('grade', context={'LEVEL_MANAGE': True})
        self.assertFalse(self.model().identity_entry_change_allowed({'g', 'peer'}, 'g', 'grade', 'peer', 'context', 'LEVEL_MANAGE', False))
        self.assertTrue(self.model().identity_entry_change_allowed({'g'}, 'g', 'grade', 'peer', 'context', 'LEVEL_MANAGE', False))

    def test_context_management_survives_child_noncontext_override(self):
        self.ids['g'].context['LEVEL_MANAGE'] = True
        self.ids['a'].context['LEVEL_MANAGE'] = True
        self.ids['a'].general['GRADE'] = False
        m = self.model()
        self.assertTrue(m.context_allowed({'g', 'a'}, 'LEVEL_MANAGE', 'grade'))
        self.assertTrue(m.context_allowed({'g', 'a'}, 'LEVEL_MANAGE', 'a'))
        self.assertEqual(m.level({'g', 'a'}, 'shared'), 0)
        self.assertFalse(m.identity_entry_change_allowed({'g', 'a'}, 'a', 'a', 'fresh', 'general', 'GRADE', True))

    def test_poststate_guard_detects_disabling_deleting_or_moving_own_identity(self):
        self.ids['g'].context['LEVEL_MANAGE'] = True
        before = self.model()
        for change in ('disable', 'delete', 'move'):
            ids = deepcopy(self.ids)
            if change == 'disable': ids['g'].enabled = False
            elif change == 'delete':
                # Remove dependent definitions too, representing a whole-subtree deletion.
                for key in ('g', 'a', 'b'): del ids[key]
            else: ids['g'].node = 'school'
            after = Model(ids)
            self.assertFalse(before.preserves_own_management({'g'}, after, {'g'} & ids.keys()))

    def test_explicit_grant_survives_grantor_losing_permission(self):
        self.ids['g'].context['LEVEL_MANAGE'] = True
        self.assertTrue(self.model().identity_entry_change_allowed({'g'}, 'g', 'grade', 'a', 'general', 'GRADE', True))
        self.ids['a'].general['GRADE'] = True  # persisted authorized entry
        self.ids['g'].general['GRADE'] = False
        self.assertTrue(self.model().capability({'a'}, 'GRADE'))

    def test_explicit_grant_survives_grantor_management_removal(self):
        self.ids['a'].spaces['shared'] = 1
        self.ids['g'].enabled = False
        self.ids['g'].context['LEVEL_MANAGE'] = False
        self.ids['g'].spaces['shared'] = 0
        self.assertEqual(self.model().level({'a'}, 'shared'), 1)

    def test_permanent_grant_still_allows_explicit_target_revocation(self):
        self.ids['a'].general['GRADE'] = True
        self.assertTrue(self.model().capability({'a'}, 'GRADE'))
        self.ids['a'].general['GRADE'] = False
        self.assertFalse(self.model().capability({'a'}, 'GRADE'))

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
            {'school_admin'}, 'school', 'SET_GROUP_STRUCTURE', 'grade'))
        self.assertFalse(self.model().management_scope_allowed(
            {'school_admin'}, 'grade', 'SET_GROUP_STRUCTURE', 'grade'))


if __name__ == '__main__':
    unittest.main(verbosity=2)
