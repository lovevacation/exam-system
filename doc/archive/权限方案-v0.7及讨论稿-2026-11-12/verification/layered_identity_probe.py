"""分层身份讨论稿的有限模型探针；不是 v0.7 或应用授权实现。

候选规则：身份定义逻辑继承；同类身份取最具体有效任职；固定授权不缩范围；
动态授权按分支求值；多参数操作在单个分支内完成匹配。反例测试通过表示
反例可复现，不表示这些行为已获批准。
"""
from dataclasses import dataclass, replace
from itertools import combinations
import unittest


PARENT = {'school': None, 'grade': 'school', 'a': 'grade',
          'b': 'grade', 'other_grade': 'school', 'c': 'other_grade'}
STUDENTS = {'sa': 'a', 'sb': 'b', 'sc': 'c'}
STAFF = {'ta': 'a', 'tb': 'b', 'tc': 'c'}


def within(node, root):
    while node is not None:
        if node == root:
            return True
        node = PARENT[node]
    return False


@dataclass(frozen=True)
class Rule:
    action: str
    mode: str                 # fixed / people / pair
    ceiling: str = 'school'
    resource: str = ''
    source: str = 'base'


@dataclass(frozen=True)
class Identity:
    node: str
    family: str
    parent: str | None
    rules: tuple = ()
    active: bool = True       # 仅控制本层使用，不关闭定义继承


def fixture():
    return {
        'teacher_grade': Identity('grade', 'teacher', None, (
            Rule('read', 'fixed', resource='shared'),
            Rule('teach', 'people', ceiling='grade'))),
        'teacher_a': Identity('a', 'teacher', 'teacher_grade'),
        'teacher_b': Identity('b', 'teacher', 'teacher_grade'),
        'dean_grade': Identity('grade', 'dean', None, (
            Rule('publish', 'people', ceiling='grade'),)),
        'marker_grade': Identity('grade', 'marker', None, (
            Rule('assign', 'pair', ceiling='grade'),)),
        'marker_a': Identity('a', 'marker', 'marker_grade'),
        'marker_b': Identity('b', 'marker', 'marker_grade'),
    }


def lineage(ids, key):
    seen = set()
    while key is not None:
        if key in seen:
            raise ValueError('identity cycle')
        seen.add(key)
        yield key
        key = ids[key].parent


def effective(ids, memberships):
    # 先验证完整引用链，不能在读到一条 ALLOW 后跳过后续环检查。
    for key in memberships:
        chain = tuple(lineage(ids, key))
        for child, parent in zip(chain, chain[1:]):
            if ids[child].family != ids[parent].family or not within(ids[child].node, ids[parent].node):
                raise ValueError('invalid identity inheritance')
    active = {k for k in memberships if ids[k].active}
    return {k for k in active if not any(
        k != child and k in set(lineage(ids, child)) for child in active)}


def allowed(ids, memberships, action, target, actor=None, revoked=frozenset()):
    for leaf in effective(ids, memberships):
        context = ids[leaf].node
        for key in lineage(ids, leaf):
            for rule in ids[key].rules:
                if rule.action != action or rule.source in revoked:
                    continue
                if rule.mode == 'fixed' and target == rule.resource:
                    return True
                if rule.mode in ('people', 'pair'):
                    node = STUDENTS[target]
                    if not (within(node, context) and within(node, rule.ceiling)):
                        continue
                    if rule.mode == 'people':
                        return True
                    # 每个分支同时证明任务对象和执行人，禁止分开并集后交叉。
                    if actor in STAFF and within(STAFF[actor], context) and within(STAFF[actor], rule.ceiling):
                        return True
    return False


@dataclass(frozen=True)
class ManagementBasis:
    root: str
    candidates: frozenset
    capabilities: frozenset
    may_appoint_admin: bool = False
    active: bool = True


def may_configure(basis, position, person, capability, admin=False):
    return (basis.active and within(position, basis.root)
            and person in basis.candidates and capability in basis.capabilities
            and (not admin or basis.may_appoint_admin))


class LayeredIdentityProbe(unittest.TestCase):
    def setUp(self):
        self.ids = fixture()

    def test_logical_reference_observes_source_edit(self):
        self.assertTrue(allowed(self.ids, {'teacher_a'}, 'read', 'shared'))
        self.ids['teacher_grade'] = replace(self.ids['teacher_grade'], rules=(
            Rule('read', 'fixed', resource='new_shared'),))
        self.assertFalse(allowed(self.ids, {'teacher_a'}, 'read', 'shared'))
        self.assertTrue(allowed(self.ids, {'teacher_a'}, 'read', 'new_shared'))
        self.assertEqual(self.ids['teacher_a'].rules, ())

    def test_disabled_parent_definition_can_be_inherited(self):
        self.ids['teacher_grade'] = replace(self.ids['teacher_grade'], active=False)
        self.assertTrue(allowed(self.ids, {'teacher_a'}, 'teach', 'sa'))
        self.assertFalse(allowed(self.ids, {'teacher_grade'}, 'teach', 'sa'))

    def test_leaf_overrides_same_chain(self):
        memberships = {'teacher_grade', 'teacher_a'}
        self.assertTrue(allowed(self.ids, memberships, 'teach', 'sa'))
        self.assertFalse(allowed(self.ids, memberships, 'teach', 'sb'))

    def test_sibling_union(self):
        memberships = {'teacher_a', 'teacher_b'}
        self.assertTrue(allowed(self.ids, memberships, 'teach', 'sa'))
        self.assertTrue(allowed(self.ids, memberships, 'teach', 'sb'))
        self.assertFalse(allowed(self.ids, memberships, 'teach', 'sc'))

    def test_roles_do_not_suppress_other_families(self):
        memberships = {'teacher_a', 'dean_grade'}
        self.assertFalse(allowed(self.ids, memberships, 'teach', 'sb'))
        self.assertTrue(allowed(self.ids, memberships, 'publish', 'sb'))

    def test_local_increment_does_not_change_parent_or_sibling(self):
        self.ids['teacher_a'] = replace(self.ids['teacher_a'], rules=(
            Rule('read', 'fixed', resource='a_notes', source='local'),))
        self.assertTrue(allowed(self.ids, {'teacher_a'}, 'read', 'a_notes'))
        for key in ('teacher_grade', 'teacher_b'):
            self.assertFalse(allowed(self.ids, {key}, 'read', 'a_notes'))

    def test_source_revocation_disables_dependent_read(self):
        self.assertFalse(allowed(self.ids, {'teacher_a'}, 'read', 'shared', revoked={'base'}))

    def test_single_grade_appointment_needs_no_upper_dean_membership(self):
        basis = ManagementBasis('grade', frozenset({'zhang'}), frozenset({'publish'}))
        self.assertTrue(may_configure(basis, 'grade', 'zhang', 'publish'))
        self.assertTrue(allowed(self.ids, {'dean_grade'}, 'publish', 'sb'))

    def test_management_boundaries(self):
        basis = ManagementBasis('grade', frozenset({'zhang'}), frozenset({'publish'}))
        for position, person, capability, admin in (
            ('school', 'zhang', 'publish', False),
            ('other_grade', 'zhang', 'publish', False),
            ('grade', 'outsider', 'publish', False),
            ('grade', 'zhang', 'read_secret', False),
            ('grade', 'zhang', 'publish', True),
        ):
            with self.subTest(position=position, person=person, capability=capability, admin=admin):
                self.assertFalse(may_configure(basis, position, person, capability, admin))

    def test_no_splicing_management_bases(self):
        bases = (
            ManagementBasis('grade', frozenset({'li'}), frozenset({'publish'})),
            ManagementBasis('other_grade', frozenset({'zhang'}), frozenset({'publish'})),
        )
        self.assertFalse(any(may_configure(b, 'grade', 'zhang', 'publish') for b in bases))

    def test_pair_union_preserves_branch_correlation(self):
        memberships = {'marker_a', 'marker_b'}
        self.assertTrue(allowed(self.ids, memberships, 'assign', 'sa', 'ta'))
        self.assertTrue(allowed(self.ids, memberships, 'assign', 'sb', 'tb'))
        self.assertFalse(allowed(self.ids, memberships, 'assign', 'sa', 'tb'))

    def test_counterexample_separate_unions_allow_cross_pair(self):
        pairs = {('sa', 'ta'), ('sb', 'tb')}
        task_union = {p[0] for p in pairs}
        people_union = {p[1] for p in pairs}
        self.assertTrue('sa' in task_union and 'tb' in people_union)
        self.assertNotIn(('sa', 'tb'), pairs)

    def test_counterexample_removing_child_expands_parent(self):
        self.assertFalse(allowed(self.ids, {'teacher_grade', 'teacher_a'}, 'teach', 'sb'))
        self.assertTrue(allowed(self.ids, {'teacher_grade'}, 'teach', 'sb'))

    def test_counterexample_disabling_child_expands_parent(self):
        memberships = {'teacher_grade', 'teacher_a'}
        self.assertFalse(allowed(self.ids, memberships, 'teach', 'sb'))
        self.ids['teacher_a'] = replace(self.ids['teacher_a'], active=False)
        self.assertTrue(allowed(self.ids, memberships, 'teach', 'sb'))

    def test_counterexample_independent_tenure_cannot_be_inferred(self):
        # 仅有“人员属于哪些身份”时，两种不同业务意图输入相同，无法区别。
        memberships = {'teacher_grade', 'teacher_a'}
        self.assertFalse(allowed(self.ids, memberships, 'teach', 'sb'))
        # 若年级任职本来是独立兼任，该结果恰好取消了其应保留的年级资格。

    def test_counterexample_identity_cycle_rejected(self):
        self.ids['teacher_grade'] = replace(self.ids['teacher_grade'], parent='teacher_a')
        with self.assertRaises(ValueError):
            allowed(self.ids, {'teacher_a'}, 'read', 'shared')

    def test_finite_membership_enumeration(self):
        keys = ('teacher_grade', 'teacher_a', 'teacher_b')
        for size in range(4):
            for selected in combinations(keys, size):
                with self.subTest(selected=selected):
                    self.assertFalse(allowed(self.ids, selected, 'teach', 'sc'))
                    self.assertEqual(allowed(self.ids, selected, 'read', 'shared'), bool(selected))


if __name__ == '__main__':
    unittest.main(verbosity=2)
