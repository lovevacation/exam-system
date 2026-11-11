import json

# 独立语义模拟；不是项目实现。每份已有配置均为完整配置，未列动作=false。
PARENT = {
    'S': None, 'CS': 'S', 'Y24': 'CS', 'C1': 'Y24', 'C2': 'Y24',
    'K': 'C1', 'Q': 'K', 'H': 'C1', 'P': 'CS',
    'ART': 'S', 'D1': 'ART',
    'T': None, 'FULL': 'T', 'ASSIST': 'T', 'M': None,
}
R, X, D, E = 'read', 'practice', 'download', 'edit'
RULES = {
    'B': {'S': {R, X}, 'CS': {R, X, D}, 'C1': {R, X},
          'P': {R, X, D}, 'T': {R, X, D},
          'FULL': {R, X, D, E}, 'ASSIST': {R, X}},
    'W': {'CS': {R, D}, 'P': {R, D, E}},
    'F': {'T': {R, D}, 'FULL': {R, D, E}, 'ASSIST': {R}},
}
PEOPLE = {
    '小陈': ['C1'], '小林': ['K', 'P'], '小吴': ['C2'],
    '小赵': ['C1', 'C2'], '小杜': ['K', 'FULL'],
    '小孟': ['K', 'ASSIST'], '小安': ['D1'],
    '李老师': ['FULL'], '王助教': ['ASSIST'], '陈教务': ['M'],
}

def ancestors(group):
    result = []
    seen = set()
    while group is not None:
        assert group not in seen, '组树不得有环'
        seen.add(group)
        result.append(group)
        group = PARENT[group]
    return result

def evaluate(rules, leaves):
    memberships = set().union(*(set(ancestors(g)) for g in leaves))
    candidates = memberships.intersection(rules)
    retained = {
        g for g in candidates
        if not any(g != h and g in ancestors(h) for h in candidates)
    }
    allowed = set().union(*(rules[g] for g in retained))
    return {'allowed': sorted(allowed), 'basis': sorted(retained)}

# 这些是为验证场景明确给定的管理范围，不是擅自确定产品默认值。
CAPS = {
    'owner': [('B', None, {R, X, D, E}, True),
              ('W', None, {R, D, E}, True), ('F', None, {R, D, E}, True)],
    'college': [('B', 'CS', {R, X, D}, True), ('W', 'CS', {R, D, E}, True)],
    'year': [('B', 'Y24', {R, X, D}, True)],
    'class': [('B', 'C1', {D}, False), ('B', 'C1', {R, X}, True)],
    'contest': [('B', 'K', {R, X}, True)],
    'project': [('B', 'P', {R, X, D}, True), ('W', 'P', {R, D, E}, True)],
}

def can_set(actor, resource, target_group, action):
    for res, scope, actions, include_self in CAPS[actor]:
        if res != resource or action not in actions:
            continue
        if scope is None:
            return True
        if scope in ancestors(target_group) and (scope != target_group or include_self):
            return True
    return False

checks = []
def check(name, actual, expected):
    assert actual == expected, (name, actual, expected)
    checks.append({'case': name, 'result': actual})

expected_b = {
    '小陈': {R, X}, '小林': {R, X, D}, '小吴': {R, X, D},
    '小赵': {R, X}, '小杜': {R, X, D, E}, '小孟': {R, X},
    '小安': {R, X}, '李老师': {R, X, D, E},
    '王助教': {R, X}, '陈教务': set(),
}
for who, expected in expected_b.items():
    check(who + '：题库B使用结果', set(evaluate(RULES['B'], PEOPLE[who])['allowed']), expected)
check('项目成员可编辑知识库', E in evaluate(RULES['W'], PEOPLE['小林'])['allowed'], True)
check('普通班成员不能编辑知识库', E in evaluate(RULES['W'], PEOPLE['小陈'])['allowed'], False)
check('普通学生不能读备课资料', R in evaluate(RULES['F'], PEOPLE['小陈'])['allowed'], False)
check('兼教师身份可读备课资料', R in evaluate(RULES['F'], PEOPLE['小杜'])['allowed'], True)
check('助教普通使用不自动取得下载', D in evaluate(RULES['B'], PEOPLE['王助教'])['allowed'], False)
check('资源授权者不自动取得正文读取', R in evaluate(RULES['B'], PEOPLE['陈教务'])['allowed'], False)

check('班主任不能改本班被保护的下载项', can_set('class', 'B', 'C1', D), False)
check('班主任在被授条件下可改子组下载项', can_set('class', 'B', 'K', D), True)
check('班主任不能跨到二班授权', can_set('class', 'B', 'C2', D), False)
check('班主任不能管理学院直属项目组', can_set('class', 'B', 'P', D), False)
check('个人编辑能力不等于可向班级授出编辑', can_set('class', 'B', 'K', E), False)
check('竞赛助教不能授出未获管理的下载', can_set('contest', 'B', 'Q', D), False)
check('竞赛助教可管理下级读取', can_set('contest', 'B', 'Q', R), True)
check('年级管理员不能处理年级之外的项目组', can_set('year', 'B', 'P', D), False)
check('学院管理员可处理学院直属项目组', can_set('college', 'B', 'P', D), True)
check('个人不能下载仍可依据项目管理资格分配下载',
      can_set('project', 'B', 'P', D) and D not in evaluate(RULES['B'], PEOPLE['王助教'])['allowed'], True)
check('竞赛与项目两项管理任命不能拼接成整理组下载管理',
      any(can_set(role, 'B', 'Q', D) for role in ('contest', 'project')), False)

# 已授子组修改能力可以绕开“仅锁本组”对效果的保护。
changed = {g: set(v) for g, v in RULES['B'].items()}
changed['K'] = {R, X, D}
check('本组不可改但可给子组下载时：子组恢复下载',
      D in evaluate(changed, ['K'])['allowed'], True)

changed = {g: set(v) for g, v in RULES['B'].items()}
changed['CS'] = {R, X}
check('学院关闭下载：无明确例外的二班失去下载', D in evaluate(changed, ['C2'])['allowed'], False)
check('学院关闭下载：项目组明确允许仍保留', D in evaluate(changed, ['K', 'P'])['allowed'], True)

changed = {g: set(v) for g, v in RULES['B'].items()}
changed['C1'] = set()
check('一班明确全部关闭：单一班级身份无访问', evaluate(changed, ['C1'])['allowed'], [])
check('一班明确全部关闭：独立项目允许仍可用', D in evaluate(changed, ['C1', 'P'])['allowed'], True)
check('一班明确全部关闭：独立教师允许仍可用', D in evaluate(changed, ['C1', 'FULL'])['allowed'], True)

changed = {g: set(v) for g, v in RULES['B'].items()}
del changed['C1']
check('删除一班覆盖恢复学院下载', D in evaluate(changed, ['C1'])['allowed'], True)

changed = {g: set(v) for g, v in RULES['B'].items()}
del changed['P']
check('另属无独立配置项目组不补回被覆盖祖先允许',
      D in evaluate(changed, ['C1', 'P'])['allowed'], False)

changed = {g: set(v) for g, v in RULES['B'].items()}
changed['C2'] = {R, X, D}
check('二班明确独立允许后双班成员可下载', D in evaluate(changed, ['C1', 'C2'])['allowed'], True)

base = {g: set(v) for g, v in RULES['B'].items()}
del base['P']
check('二班兼无明确配置项目组：原本可下载', D in evaluate(base, ['C2', 'P'])['allowed'], True)
base['P'] = {R, X}
check('新增项目明确只读下载配置可压住共同祖先来源', D in evaluate(base, ['C2', 'P'])['allowed'], False)

# 未定继承粒度：同一组只写了下载=false，读取未配置。
partial = {'CS': {R: True, D: True}, 'C1': {D: False}}
whole = {g: {action for action, flag in values.items() if flag} for g, values in partial.items()}
check('部分配置按整份覆盖解释：读取也失去', R in evaluate(whole, ['C1'])['allowed'], False)
per_action = set()
for action in (R, D):
    declared = {g: ({action} if values[action] else set())
                for g, values in partial.items() if action in values}
    per_action.update(evaluate(declared, ['C1'])['allowed'])
check('部分配置按逐权限继承解释：读取保留', R in per_action, True)

# 未定两棵树的组合顺序：更具体资源与更具体接收组交叉。
cross = {('CS', 'dir'): True, ('C1', 'dir'): False, ('CS', 'leaf'): True}
locations = ['leaf', 'dir']
collapsed = {}
for group in {g for g, _ in cross}:
    for loc in locations:
        if (group, loc) in cross:
            collapsed[group] = {D} if cross[(group, loc)] else set()
            break
check('先按每组取最近资源配置再组覆盖：下载关闭',
      D in evaluate(collapsed, ['C1'])['allowed'], False)
other_order = None
for loc in locations:
    local = {g: ({D} if flag else set()) for (g, r), flag in cross.items() if r == loc}
    result = evaluate(local, ['C1'])
    if result['basis']:
        other_order = D in result['allowed']
        break
check('先取最近资源层再组覆盖：下载允许', other_order, True)

def serializable(value):
    if isinstance(value, set):
        return sorted(value)
    raise TypeError(type(value).__name__)

summary = {
    'assumption': '完整明确配置；祖先候选被任一匹配后代明确候选覆盖；剩余独立候选允许并集',
    'group_count': len(PARENT), 'people_count': len(PEOPLE),
    'checks_passed': len(checks),
    'people': {
        who: {resource: evaluate(rules, leaves) for resource, rules in RULES.items()}
        for who, leaves in PEOPLE.items()
    },
    'checks': checks,
}
print(json.dumps(summary, ensure_ascii=False, indent=2, default=serializable))
