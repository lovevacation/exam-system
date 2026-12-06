"""Add business rules and examples to Spring MVC's exported OpenAPI document."""
import json
import re
import sys
from pathlib import Path

ROOT = 'com.lazy.examsystem.'
COMPONENTS = '#/components/schemas/'
MODULES = {
    'session': ('账号登录与会话', 'es-auth', '账号密码登录及 Redis 会话。'),
    'platform-audit': ('平台操作审计', 'es-organization', '仅平台管理员可读取平台及跨机构操作记录。'),
    'platform-entitlement': ('平台权益与机构 AI', 'es-organization', 'VIP 和机构 AI 任命分别生效。机构 AI 还须满足资源权限。'),
    'platform-resource': ('平台公共资源', 'es-organization', '匿名读取已公开资源。草稿和发布操作限平台管理员。'),
    'organization': ('机构与权限', 'es-organization', '管理请求按本机构和所选层级鉴权。'),
    'space': ('空间与引用', 'es-space', '空间档位为关闭、读取、维护和管理。目录只负责分类。'),
    'public-space': ('公开空间', 'es-space', '登录用户可读取启用且对外开放的空间及公开引用，无需机构成员身份。'),
    'question': ('题库与附件', 'es-questionbase', '题库读取校验实际空间引用。草稿写入、维护答案还需题库维护能力和对应空间档位。'),
    'public-question': ('公开题库', 'es-questionbase', '登录用户可读取对外开放空间的题面、版本和题面附件。'),
    'paper': ('组卷与快照', 'es-exam', '编辑需要组卷资格和试卷业务关系。写入校验修订号和来源，快照保存后不可变。'),
    'exam': ('考试与发布', 'es-exam', '组织操作检查上下文的本层考试组织能力及负责人关系。个人入口校验冻结名单。'),
    'attempt': ('正式作答', 'es-exam', '仅冻结名单中的本人可作答。服务端计算截止时间，校验修订和题位。'),
    'grading': ('阅卷、成绩与归档', 'es-exam', '阅卷校验考试范围和任务分派。归档访问检查当前空间权限，个人成绩按开放档位返回。'),
    'learning': ('个人刷题与自测', 'es-exam', '开始需 SELF_LEARN 和源空间 READ。记录限有效机构成员本人，反馈重新校验源引用及期限。'),
    'wrong-question': ('错题本', 'es-exam', '仅当前机构的本人账号可读取或修改错题。每次查看原题引用时重新检查题库权限。'),
    'classroom-quiz': ('课堂小测', 'es-exam', '组织操作检查本层 QUIZ_ASSIGN 和负责人关系。作答限当前机构的冻结分派成员本人。'),
}

RULES = {
    ('platform-entitlement', 'grantVip'): '仅平台管理员可修改。使用当前 revision，初次为 0。结束时间必须晚于生效时间且未过期。',
    ('platform-entitlement', 'revokeVip'): '仅平台管理员可撤销。提交当前 revision。',
    ('platform-entitlement', 'organizationAi'): '校验当前机构有效成员绑定，返回 VIP 和机构角色的两种资格。',
    ('platform-resource', 'create'): '以草稿创建平台资源。metadata 是 JSON，附件可选且最大 1 MiB。',
    ('platform-resource', 'attachment'): '仅返回仍公开的资源附件，以下载方式传输。',
    ('platform-resource', 'visibility'): 'published=true 公开发布，false 取消公开。',
    ('platform-audit', 'events'): '按时间和编号倒序分页。继续读取时同时传上一页末行的 occurredAt 和 id 作为 beforeAt 和 beforeId。使用游标时 offset 须为 0。',
    ('organization', 'audits'): '保留当前机构、管理范围及筛选条件。使用上一页末行的 occurredAt 和 id 作为 beforeAt 和 beforeId 继续查询。使用游标时 offset 须为 0。',
    ('organization', 'platformAccess'): '查询当前账号的真实平台管理资格，无需机构上下文。',
    ('organization', 'managementNodes'): '列出当前有效成员拥有本层管理资格的操作层级。每个后续写操作仍独立检查权限与目标范围。',
    ('organization', 'memberByLogin'): '在所选层级获得管理资格后，按完整登录名绑定有效账号。原 accountId 入口继续支持。',
    ('organization', 'lookupAccount'): '仅平台管理员可按完整登录名查找有效账号。返回 id 与登录名，未知或停用账号返回 404。',
    ('organization', 'account'): '仅平台管理。登录名唯一，密码至少 12 字符且 BCrypt 输入最多 72 字节。',
    ('organization', 'org'): '仅平台管理。accountId 指向首任根管理账号。',
    ('organization', 'organizations'): '按已认证账号查找当前绑定且有效的机构成员记录。',
    ('organization', 'grant'): 'allowed=true 授予，false 显式关闭，null 移除配置并恢复继承。',
    ('organization', 'access'): 'level 为 0 关闭、1 读取、2 维护、3 管理。null 恢复继承。',
    ('organization', 'previousBindings'): '按登录账号查询可恢复的旧机构人员绑定，无需选择机构。',
    ('organization', 'reclaimOwnBinding'): '仅原绑定账号本人可确认。确认后保持人员停用，由机构根管理员恢复资格。',
    ('organization', 'reclaim'): '验证原绑定账号。重新绑定后由根管理恢复人员资格。',
    ('space', 'references'): '可用 directoryId 筛选直接目录，传 root 仅列根目录，省略则列整个空间。type 可限定资源类型。筛选先于 limit 和 offset 分页。',
    ('organization', 'configurationTemplates'): '读取选定操作层级的推荐机构划分和身份。仅本层管理身份可列出，allowed 说明功能权限是否齐备。school-local-grading 与 training-local-grading 给新建班级管理员授予 GRADE。',
    ('organization', 'applyTemplate'): '必须发送 Idempotency-Key，并提供当前机构策略 revision。原子创建层级、身份及授权。仅机构根层级的结构模板可以启用 includeSpaces。branchName 可替换第一级名称。',
    ('organization', 'learningPolicy'): '根管理操作。会话 1–86400 秒，成绩期限不短于会话且最多 31536000 秒，两者从开始时计。',
    ('organization', 'memberState'): '根管理操作。变更后至少保留一名可登录的根管理者，自退还要求同组接任。',
    ('organization', 'nodeState'): '管理操作限严格下级。移动校验目标范围、无环及身份父引用，删除保留节点标识。',
    ('organization', 'roleState'): '删除前处理任命及子身份。变更继承或启停时以操作前权限检查增权。',
    ('organization', 'category'): '分类为 STUDENT、STAFF、OTHER。同一成员可有多个归属分类。',
    ('space', 'attach'): '目录须属于目标空间。需来源 MANAGE 及目标 MAINTAIN。同一目录不能重复挂载同一资源。',
    ('space', 'update'): '修改需 MANAGE 和当前空间修订号。含个人考试资源的空间禁止公开。',
    ('question', 'draftAttachments'): '仅当前编辑者可列出其有权维护草稿的附件。每项包含文件名、类型、大小和题面或答案用途。',
    ('question', 'upload'): 'multipart/form-data，包含 revision、purpose 和 file。接受签名匹配的 PNG、JPEG、GIF、WebP、PDF。默认单文件上限 1 MiB。',
    ('question', 'save'): 'content 须匹配题型。草稿内嵌附件须来自该草稿且用途一致。',
    ('question', 'complete'): '生成不可变题目版本，提交时重查草稿、来源和目标权限。',
    ('paper', 'transferCandidates'): '仅当前负责人查询。按账号有效且具备组卷资格筛选本机构接收人，分页可能为空但仍有后续游标。',
    ('paper', 'layout'): '结构按章节和题组定义，计分采用非负两位小数。',
    ('paper', 'fill'): '使用 fill-preview 的候选摘要检测候选变化。随机选择仍受题型、去重和当前空间权限约束。',
    ('paper', 'snapshotSubmit'): '整卷提交覆盖全部题位，包含原题、版本及真实空间引用，保存完整不可变快照。',
    ('exam', 'contexts'): '仅返回当前机构成员具备本层 EXAM_ORGANIZE 的层级及名称路径。',
    ('exam', 'list'): '可选 contextId 限定当前组织层级，服务端校验该层级资格并默认排除已归档活动。archived=true 时只列本层已归档活动。省略 contextId 时返回所有当前有资格管理的本人考试。',
    ('exam', 'coordinates'): '列出本层及下级的有效身份坐标，nodePath 表示从机构根开始的名称路径。按角色 ID 分页。',
    ('exam', 'snapshot'): '检查本层考试组织资格和本人用卷资格。只返回题面投影。',
    ('exam', 'takeovers'): '按层级分页返回由其他负责人持有的未归档考试，接管需另行提交当前修订和理由。',
    ('exam', 'create'): 'contextId 固定考试组织层级，config.snapshotId 指向已保存快照。',
    ('exam', 'publish'): '先调用 candidate-preview，使用返回的 digest 作为 expectedRosterDigest，并提交当前修订号。发布冻结名单。',
    ('exam', 'preview'): '按机构上下文及本层或下级的人员坐标生成候选名单和摘要。',
    ('attempt', 'save'): 'answers 以题位为键，值的字段由题型决定。null 可清除对应题位。',
    ('attempt', 'submit'): '提交当前答卷修订及最终答案变更。完全相同的提交可重试。',
    ('grading', 'archivedResults'): '仅当前负责人可读，校验本场组织资格、目标空间读权限，以及同机构下仍可读取的本场成绩引用。',
    ('grading', 'archivedChanges'): '仅当前负责人可读，要求目标空间仍可读取该成绩引用且成绩属于本场。',
    ('grading', 'failedSubmissionJobs'): '仅当前负责人分页查看停止自动重试的评分任务。',
    ('grading', 'recoverSubmissionJob'): '提交当前 recoveryRevision。重新排队并重置重试次数，不修改封存答卷。',
    ('grading', 'archive'): '需负责人及目标私有空间管理资格。考试已结束、阅卷完成且无活动纠错才可归档。',
    ('grading', 'assign'): '每项提交真实阅卷人、成绩及两类修订号。纠错通过 CORRECTION 分派。',
    ('grading', 'policy'): '开放档位为 HIDDEN、SCORE、DETAILS。本人查分时按当前档位投影。',
    ('grading', 'archivedBody'): '按实际资源类型返回正式成绩、作答映射或整卷题面。',
    ('wrong-question', 'mark'): '从已判分的本人记录标记题位。activityId 是学习记录、课堂小测或正式考试编号，课堂小测另需 attemptId。同一份作答的同一题位重复提交返回已有记录。',
    ('wrong-question', 'retry'): '从本人错题按指定选题策略创建新练习。默认使用题库原版本。检查当前题库引用、所选版本和个人学习资格。',
    ('learning', 'createTest'): '保存本人可重做自测。配置时间模式、每次时限、次数上限、重抽及参考反馈开放规则。',
    ('learning', 'testPlans'): '按 ID 游标分页读取本人自测计划、已用次数和最近一次答卷。',
    ('learning', 'beginTest'): '传入计划最近一次答卷编号，首次可省略。重试恢复已有答卷。截止后自动提交最后保存的作答。',
    ('learning', 'selectionStrategies'): '返回当前已注册的组卷、小测和自测策略。自测包含错题策略及其候选来源。每组首项为默认策略。',
    ('wrong-question', 'note'): '使用当前 revision 修改不超过 2000 字符的备注。并发更新返回 409。',
    ('wrong-question', 'detail'): 'answerAvailable 表明是否可以读取原作答。为 true 且 answer 为空表示原题未作答。题库引用不可用时 reference 为空。正式考试的作答按当前开放档位读取。',
    ('classroom-quiz', 'wrongItems'): '仅在本场所有学生作答期限结束后返回本人该次小测的失分题位。截止前返回 409。',
    ('learning', 'start'): '策略须输出 1–50 道有效且不重复的题。默认按手选题目，指定可读空间引用、不可变版本和分值。错题策略接收本人 wrongQuestionIds。混抽策略另传 questionCount 和 wrongPercent。',
    ('learning', 'practice'): '固定一道有效来源题的版本及分值，作答提交后可查看反馈。',
    ('learning', 'submit'): '提交当前作答修订，客观题自动评分。源资格撤销后未判题标记 UNAVAILABLE。',
    ('learning', 'self'): '自评限有效会话内的未评分主观题，得分不得超过题项满分。',
    ('learning', 'records'): '按 ID 游标分页返回本人记录数组。满页时可用最后一条记录的 id 作为下一页 after。会话与成绩分别到期。',
    ('learning', 'session'): '有效会话内可读取本人题面及已保存作答。题目来源须仍可读。临时自测材料过期或进程内材料丢失时返回 410。计划自测材料按独立期限保存。',
    ('learning', 'source'): '按记录定位原版本，仅返回当前有权读取的题面。记录到期后仍可尝试读取来源。',
    ('learning', 'feedback'): '限提交后、会话到期前访问。每次校验当前源空间和版本权限。',
    ('classroom-quiz', 'coordinates'): '仅列出操作层级及子层级的可选身份坐标。',
    ('classroom-quiz', 'snapshots'): '仅列出本人可以用于小测的整卷快照。',
    ('classroom-quiz', 'publish'): '关闭时间须晚于开放时间，同一请求键和内容可重试。冻结本层及子层级选中身份的考生。每道客观题 1 分。',
    ('classroom-quiz', 'extend'): '在个人关闭时间前，提供当前分派修订号并将关闭时间向后延长。单次作答仍受单次时长限制。',
    ('classroom-quiz', 'start'): '首次可省略 previousAttemptId。重做时提供最后一次答卷 ID。已创建的本次答卷可恢复。',
    ('classroom-quiz', 'paper'): '仅作答期间返回本次抽取的题面及顺序。',
    ('classroom-quiz', 'file'): '仅作答期间可下载本次选中题位的题面附件。',
    ('classroom-quiz', 'save'): '使用本次答卷的当前修订号。仅修改请求中的题位，值为 null 时清除对应作答。',
    ('classroom-quiz', 'submit'): '可附带最终答案变更，相同修订和内容的交卷可重试。截止时按已保存的答案自动评分。',
}

SUMMARIES = {
    'createTest': '保存个人自测计划',
    'testPlans': '查询个人自测计划',
    'beginTest': '开始或恢复计划自测',
    'selectionStrategies': '读取各业务的选题策略',
    'events': '分页查看平台操作审计',
    'myEntitlements': '查看本人平台权益', 'organizationAi': '查看本机构的 AI 使用资格',
    'publicOrganizations': '浏览有对外公开资料的机构', 'vip': '查看目标账号的 VIP 权益',
    'grantVip': '设置 VIP 生效和到期时间', 'revokeVip': '撤销 VIP 权益',
    'failedSubmissionJobs': '列出待恢复的自动评分任务',
    'recoverSubmissionJob': '重新排队自动评分任务',
    'transferCandidates': '列出试卷转交候选人',
    'draftAttachments': '列出草稿附件',
    'previousBindings': '列出本人可恢复绑定', 'reclaimOwnBinding': '确认恢复本人绑定',
    'browserLogin': '建立浏览器会话', 'browserSession': '恢复浏览器会话',
    'platformAccess': '查询平台管理资格', 'publicList': '列出公开资源',
    'publicDetail': '读取公开资源', 'attachment': '下载公开附件', 'manage': '列出平台资源与草稿',
    'visibility': '设置平台资源公开状态', 'clearOrganization': '清除当前机构上下文',
    'configurationTemplates': '列出机构推荐配置', 'applyTemplate': '应用机构推荐配置',
    'managementNodes': '列出可管理层级', 'memberByLogin': '按登录名绑定机构人员',
    'lookupAccount': '按登录名查找账号', 'account': '创建平台账号', 'org': '初始化机构', 'organizations': '列出账号所属机构',
    'nodeMembership': '变更节点归属', 'category': '更新归属类别', 'roleState': '调整身份状态或继承',
    'memberState': '修改人员资格或解绑', 'nodeState': '移动或删除下级节点', 'grant': '配置功能权限',
    'access': '配置身份的空间档位', 'assign': '执行分派或任命', 'audits': '分页查询权限审计',
    'permissions': '查询当前成员可用权限', 'learningPolicy': '配置机构自测期限', 'upload': '上传题目附件',
    'contexts': '列出可组织考试的层级', 'snapshot': '读取整卷快照题面',
    'archivedResults': '列出本场归档成绩', 'archivedChanges': '列出归档成绩的评分变更',
    'snapshotSubmit': '保存整卷快照', 'archive': '将正式考试归档至空间', 'publish': '发布考试并冻结名单',
    'self': '记录主观题自评分', 'reclaim': '确认原账号绑定',
}

QUIZ_SUMMARIES = {
    'wrongItems': '查看本人小测失分题位',
    'contexts': '列出可布置小测的层级', 'coordinates': '列出可分派的身份坐标',
    'snapshots': '列出可用于小测的快照', 'publish': '发布课堂小测并冻结名单',
    'assigned': '列出本人布置的小测', 'myClassroomQuizzes': '列出分派给本人的小测',
    'participants': '查看小测参与者和作答记录', 'extend': '延长参与者的小测关闭时间',
    'start': '开始、恢复或重做小测', 'current': '读取本人小测答卷状态',
    'paper': '读取本次小测题面', 'file': '下载小测题面附件',
    'save': '增量保存小测作答', 'submit': '交卷并取得小测成绩',
}

ID = '018f6c01-1242-7c6b-8cf4-7e98be182a01'
SINGLE = {'type': 'SINGLE', 'title': '选择偶数', 'body': {'text': '请选择一个偶数',
          'options': [{'id': 'a', 'text': '2'}, {'id': 'b', 'text': '3'}]},
          'solution': {'optionId': 'a'}, 'analysis': '2 能被 2 整除'}
LAYOUT = {'sections': [{'id': 'main', 'title': '客观题', 'groups': [
    {'id': 'single', 'type': 'SINGLE', 'count': 1, 'maxScore': 2}]}]}
CONFIG = {'title': '阶段测验', 'snapshotId': ID, 'startAt': '2030-06-01T01:00:00',
          'endAt': '2030-06-01T02:00:00', 'durationMinutes': 30,
          'selectors': [{'nodeId': ID, 'roleId': ID}]}
PICK = {'spaceId': ID, 'refId': ID, 'versionId': ID, 'maxScore': 2}
EXAMPLES = {
    'QuestionContent': SINGLE, 'Structure': LAYOUT, 'Config': CONFIG, 'Pick': PICK,
    'Start': {'items': [PICK]},
    'exam.web.ClassroomQuizController.Start': {'previousAttemptId': ID},
    'Publish': {'contextId': ID, 'snapshotId': ID, 'title': '课堂练习',
                'opensAt': '2030-06-01T01:00:00', 'closesAt': '2030-06-01T02:00:00',
                'durationMinutes': 15, 'questionCount': 5, 'maxAttempts': 2, 'redraw': True,
                'selectors': [{'nodeId': ID, 'roleId': ID}]},
    'Extend': {'revision': 0, 'closesAt': '2030-06-01T02:30:00', 'reason': '延长补做时间'},
    'SnapshotSubmit': {'revision': 2, 'snapshot': {'title': '阶段测验', 'structure': LAYOUT,
        'items': [{'position': 'single:1', 'questionId': ID, 'versionId': ID, 'spaceId': ID,
                   'refId': ID, 'content': SINGLE}]}},
    'Assignments': {'assignments': [{'resultId': ID, 'resultRevision': 0, 'assignmentRevision': 0,
                       'graderMemberId': ID, 'kind': 'GRADE', 'reason': '首次分派'}]},
    'Self': {'revision': 1, 'scores': [{'position': '1', 'leaf': 'item', 'earnedScore': 1.5}]},
    'Patch': {'revision': 0, 'answers': {'1': {'optionId': 'a'}}},
    'Answers': {'revision': 0, 'answers': {'single:1': {'optionId': 'a'}}},
    'ApplyTemplate': {'contextNodeId': ID, 'templateId': 'school', 'branchName': '教学部', 'includeSpaces': True, 'revision': 0},
    'MemberState': {'contextNodeId': ID, 'action': 'DISABLE', 'revision': 3},
    'NodeState': {'contextNodeId': ID, 'deleted': True, 'revision': 3},
}
FIELD_EXAMPLES = {'login': 'demo-examinee', 'password': 'example-only-1234',
                  'currentPassword': 'example-only-1234', 'newPassword': 'new-example-only-1234', 'revision': 0,
                  'sessionSeconds': 1800, 'scoreSeconds': 86400, 'level': 1, 'locked': True,
                  'assigned': True, 'allowed': True, 'mode': 'SCORE', 'contextNodeId': ID, 'expectedRosterDigest': 'a' * 64,
                  'reason': '示例操作', 'position': 'single:1', 'pos': '1', 'file': ID}
FIELD_RULES = {'selectionStrategy': '选题策略编号。可从策略目录读取，省略时使用本业务的默认策略。',
               'revision': '当前业务对象修订号，过期修订按接口规则返回 409。',
               'resultAvailability': '本人成绩状态。NOT_OPEN 尚未开放，PENDING 已开放但未出分，AVAILABLE 可读取。详情接口仍独立校验。',
               'X-Policy-Revision': '可选机构策略修订号，来自机构概要 policyRevision。',
               'Idempotency-Key': '客户端请求键，1–100 字符。同键重试应使用相同请求内容。',
               'after': '字符串游标从上一页末项取得。整数游标按版本或快照序号继续。',
               'beforeAt': '上一页末行的 occurredAt，保留原时间精度。',
               'beforeId': '与 beforeAt 配对的上一页末行审计编号。',
               'offset': '跳过的条目数，从 0 开始。', 'limit': '每页条数，1–100。',
               'org': '机构 ID。', 'contextNodeId': '所选操作层级 ID。',
               'contextId': '考试组织层级 ID。', 'context': '考试组织层级 ID。',
               'snapshot': '不可变整卷快照 ID。', 'archived': '是否仅列出已归档考试。为 true 时必须指定 contextId。',
               'actorRole': '兼容参数。与 contextNodeId 二选一。',
               'answer': '是否请求答案附件，服务端检查该入口的答案权限。',
               'purpose': 'BODY 为题面附件，ANSWER 为答案附件。',
               'position': '试卷题位键，例如 single:1。', 'pos': '自测题位键，例如 1。'}

def ref(name):
    return {'$ref': COMPONENTS + ROOT + name}

def sample(schema, schemas, name='', depth=0):
    if depth > 8:
        return {}
    if '$ref' in schema:
        key = schema['$ref'].rsplit('/', 1)[-1]
        full_name = key.removeprefix(ROOT)
        if full_name in EXAMPLES:
            return EXAMPLES[full_name]
        short = key.rsplit('.', 1)[-1]
        if short in EXAMPLES:
            return EXAMPLES[short]
        return sample(schemas[key], schemas, name, depth + 1)
    if schema.get('enum'):
        return schema['enum'][0]
    if name in FIELD_EXAMPLES:
        return FIELD_EXAMPLES[name]
    kind = schema.get('type')
    if kind == 'object':
        props = schema.get('properties', {})
        fields = schema.get('required', [])
        return {k: sample(props[k], schemas, k, depth + 1) for k in fields if k in props}
    if kind == 'array':
        return [sample(schema['items'], schemas, depth=depth + 1)]
    if kind in ('integer', 'number'):
        return schema.get('minimum', 0)
    if kind == 'boolean':
        return False
    return ID if name.endswith('Id') else '示例' * max(1, (schema.get('minLength', 1) + 1) // 2)

# Keep published schema identifiers stable when Java types move between packages.
SCHEMA_ALIASES = {
    'auth.service.SessionAccounts.BrowserSession': 'auth.SessionController.BrowserSession',
    'auth.service.AccountSessions': 'auth.AccountSessions',
    'auth.web.SessionController': 'auth.SessionController',
    'common.permission.PeopleSelector': 'common.PeopleSelector',
    'common.permission.Capability': 'common.Capability',
    'exam.model.AttemptModel': 'exam.AttemptModel',
    'exam.model.ExamModel': 'exam.ExamModel',
    'exam.model.GradingModel': 'exam.GradingModel',
    'exam.model.WrongQuestion': 'exam.WrongQuestion',
    'identity.service.PlatformEntitlements': 'identity.PlatformEntitlements',
    'paper.model.PaperModel': 'paper.PaperModel',
    'paper.model.PaperSnapshotModel': 'paper.PaperSnapshotModel',
    'paper.persistence.PaperRows': 'paper.PaperRows',
    'question.model.QuestionContent': 'question.QuestionContent',
    'question.persistence.QuestionRows': 'question.QuestionRows',
}


def stable_schema_id(name):
    for current, published in SCHEMA_ALIASES.items():
        # springdoc embeds qualified type arguments inside generic component identifiers.
        for namespace in (ROOT, 'C' + ROOT[1:]):
            name = re.sub(re.escape(namespace + current) + r'(?=\.|$)', namespace + published, name)
    return name


def stabilize_schema_refs(node):
    if isinstance(node, dict):
        ref = node.get('$ref', '')
        if ref.startswith(COMPONENTS):
            node['$ref'] = COMPONENTS + stable_schema_id(ref[len(COMPONENTS):])
        for value in node.values():
            stabilize_schema_refs(value)
    elif isinstance(node, list):
        for value in node:
            stabilize_schema_refs(value)


def export(doc):
    stabilize_schema_refs(doc)
    doc['openapi'] = '3.0.3'
    doc['info'] = {'title': 'Exam System API', 'version': '0.0.1-SNAPSHOT',
                   'description': 'Java 服务与 Caddy 网关共用的 HTTP API。所有路径已包含 /api。'}
    doc['servers'] = [{'url': 'http://localhost:8080', 'description': '本地网关或聚合服务'}]
    doc['tags'] = [{'name': label, 'description': rule} for label, _, rule in MODULES.values()]
    doc['security'] = [{'bearerAuth': []}, {'browserSession': []}, {'basicAuth': []}]
    components = doc['components']
    components['securitySchemes'] = {'basicAuth': {'type': 'http', 'scheme': 'basic', 'description': '开发兼容模式'},
                                     'bearerAuth': {'type': 'http', 'scheme': 'bearer'},
                                     'browserSession': {'type': 'apiKey', 'in': 'cookie', 'name': '__Host-exam-session',
                                                        'description': '由同源浏览器自动携带，开发 HTTP 模式使用 exam-session-dev。写请求需 X-Exam-Browser: 1。'}}
    browser_write_header = {'name': 'X-Exam-Browser', 'in': 'header',
                            'description': '同源浏览器写入标记。使用会话 Cookie 时必填。',
                            'schema': {'type': 'string', 'enum': ['1']}}
    components.setdefault('parameters', {})['BrowserWrite'] = browser_write_header
    schemas = components['schemas'] = {
        stable_schema_id(name): schema for name, schema in components['schemas'].items()
    }
    request_id = {'description': '用于关联访问日志、操作审计和异步任务的请求编号。',
                  'schema': {'type': 'string', 'format': 'uuid'}}
    components.setdefault('headers', {})['RequestId'] = request_id
    audit_schemas = ('persistence.Rows.Audit', 'organization.model.PlatformAuditEvent')
    for name in audit_schemas:
        schemas[ROOT + name]['properties']['requestId'].update(format='uuid', nullable=True)
    schemas[ROOT + 'organization.model.PlatformAuditEvent']['properties']['orgId']['nullable'] = True
    browser_view = schemas[ROOT + 'auth.SessionController.BrowserSession']
    organization = browser_view['properties']['organization']
    browser_view['properties']['organization'] = {'type': 'object', 'nullable': True, 'allOf': [organization],
                                                  'description': '当前机构上下文无效或未选机构时为 null。'}
    components['responses'] = {
        code: {'description': label, **({'content': {'application/json': {'schema': {
            'type': 'object', 'required': ['message'], 'properties': {'message': {'type': 'string'}}},
            'example': {'message': example}}}} if example else {})}
        for code, label, example in [
            ('400', '请求格式、参数或业务字段不合法', '请求字段不合法'),
            ('401', '缺少有效身份凭据或会话已失效', None),
            ('403', '当前账号、身份或资源权限不足', '需要有效账号和机构成员身份'),
            ('404', '对象不存在或当前入口不可见', '对象不存在或不可访问'),
            ('409', '状态、修订或幂等请求冲突', '机构策略已变化'),
            ('410', '会话结束或临时材料过期', '自测临时材料已到期'),
            ('413', '上传、材料或存储超限', '附件超过上传大小限制'),
            ('429', '创建速率或并行会话超限', '创建过于频繁'),
        ]
    }
    request_header = {'$ref': '#/components/headers/RequestId'}
    for response in components['responses'].values():
        response.setdefault('headers', {})['X-Request-Id'] = request_header
    required = {
        'exam.ExamModel.Config': list(CONFIG), 'common.PeopleSelector.Coordinate': ['nodeId', 'roleId'],
        'paper.PaperModel.Structure': ['sections'], 'exam.service.LearningService.Pick': list(PICK),
        'question.QuestionContent': ['type', 'title', 'body'],
    }
    for name, fields in required.items():
        schemas[ROOT + name]['required'] = fields
    answer_key = ROOT + 'question.QuestionContent.Answers'
    schemas[answer_key] = {'type': 'object', 'properties': {
        'solution': ref('question.QuestionContent.Solution'), 'analysis': {'type': 'string'},
        'children': {'type': 'object', 'additionalProperties': {'$ref': COMPONENTS + answer_key}}}}
    constraints = {
        ('exam.ExamModel.Config', 'durationMinutes'): {'minimum': 1, 'maximum': 10080},
        ('exam.ExamModel.Config', 'title'): {'minLength': 1, 'maxLength': 200},
        ('exam.web.LearningController.Start', 'items'): {'maxItems': 50},
        ('exam.web.GradingController.Open', 'mode'): {'enum': ['HIDDEN', 'SCORE', 'DETAILS']},
        ('question.web.QuestionController.State', 'state'): {'enum': ['ACTIVE', 'RETIRED']},
        ('organization.web.OrganizationController.LearningPolicy', 'sessionSeconds'): {'minimum': 1, 'maximum': 86400},
        ('organization.web.OrganizationController.LearningPolicy', 'scoreSeconds'): {'minimum': 1, 'maximum': 31536000},
    }
    for (name, field), values in constraints.items():
        schemas[ROOT + name]['properties'][field].update(values)
    for name, schema in schemas.items():
        for field, details in schema.get('properties', {}).items():
            if field in FIELD_RULES and '$ref' not in details:
                details.setdefault('description', FIELD_RULES[field])
            if details.get('format') == 'date-time' and not name.startswith(ROOT + 'auth.'):
                # LocalDateTime has an offset-free wire representation.
                details.pop('format')
                details['example'] = '2030-06-01T01:00:00'
                details['description'] = 'ISO 8601 本地日期时间，不带偏移。考试时间按 UTC 解释。'
        if name.endswith(('.GrantInput', '.SpaceGrant')):
            field = 'allowed' if name.endswith('.GrantInput') else 'level'
            schema['properties'][field]['nullable'] = True
    for path, methods in doc['paths'].items():
        for method, op in methods.items():
            group = op['tags'][0].removesuffix('-controller')
            label, module, rule = MODULES[group]
            action = re.sub(r'_\d+$', '', op['operationId'])
            op['operationId'] = group.replace('-', '_') + '_' + action + '_' + method + re.sub(r'[^a-zA-Z0-9]+', '_', path)
            if group == 'session':
                if action in ('login', 'browserLogin'):
                    op['security'] = []
                elif action == 'browserSession':
                    op['security'] = [{'browserSession': []}]
                else:
                    op['security'] = [{'bearerAuth': []}, {'browserSession': []}]
                op['parameters'] = [p for p in op.get('parameters', []) if p['name'].lower() != 'authorization']
                op['description'] = {
                    'login': '使用平台创建的账号和密码。返回随机令牌及截止时间。',
                    'session': '查询会话的账号、截止时间及记录的机构绑定。',
                    'browserLogin': '同源页面使用账号和密码登录，成功置入 HttpOnly 会话 Cookie。',
                    'browserSession': '使用浏览器 Cookie 恢复登录账号。仅在原机构成员绑定仍有效时返回机构。',
                    'select': '校验有效人员绑定，选择本次会话使用的机构。',
                    'clearOrganization': '清除当前机构与成员绑定，保留当前登录会话。',
                    'logout': '撤销当前令牌。对已失效的令牌可重复调用。',
                    'logoutAll': '推进账号版本，使所有旧会话在短缓存期内失效。',
                    'changePassword': '验证旧密码，更新密码与账号版本。',
                }.get(action, '')
            op['tags'] = [label]
            op['x-module'] = module
            summaries = QUIZ_SUMMARIES if group == 'classroom-quiz' else SUMMARIES
            if group == 'wrong-question':
                summaries = {'mark': '标记本人错题', 'list': '查询本人错题列表', 'detail': '读取错题详情',
                             'note': '保存错题备注', 'delete': '移除错题', 'retry': '开始错题重练'}
            op['summary'] = summaries.get(action, f'{method.upper()} {path}')
            op['description'] = rule + op.get('description', '') + RULES.get((group, action), '')
            # Only the platform library is anonymous. External organization resources require login.
            public = path.startswith('/api/public/platform/resources')
            if public:
                op['security'] = []
            params = op.get('parameters', [])
            cookie_write = method not in ('get', 'head', 'options') and not public and action != 'login'
            if group == 'question' and action == 'upload':
                formats = op['requestBody']['content']
                formats['multipart/form-data'] = formats.pop('application/json')
                body = formats['multipart/form-data']['schema']
                body['properties']['file']['description'] = '二进制 PNG、JPEG、GIF、WebP 或 PDF。'
                for p in list(params):
                    if p['name'] in ('purpose', 'revision'):
                        name = p['name']
                        body['properties'][name] = {**p['schema'], 'description': FIELD_RULES[name]}
                        body['required'].append(name)
                        body['properties'][name]['example'] = 0 if name == 'revision' else 'BODY'
                        params.remove(p)
                op['requestBody']['required'] = True
            if group == 'platform-resource' and action == 'create':
                formats = op['requestBody']['content']
                data = formats.get('multipart/form-data') or formats.pop('application/json')
                formats['multipart/form-data'] = data
                data['encoding'] = {'metadata': {'contentType': 'application/json'}}
                data['example'] = {'metadata': {'title': '考生操作手册', 'description': '介绍登录和交卷流程。'}}
                op['requestBody']['required'] = True
            for p in params:
                name, schema = p['name'], p['schema']
                p.setdefault('description', FIELD_RULES.get(name, f'{name} 请求参数。'))
                if group == 'organization' and action == 'lookupAccount' and name == 'login':
                    schema.update(minLength=1, maxLength=200)
                if name == 'limit':
                    schema.update(minimum=1, maximum=100)
                if name in ('offset', 'after') and schema.get('type') == 'integer':
                    schema['minimum'] = 0
                    if name == 'offset' and group in ('space', 'public-space'):
                        schema['maximum'] = 100000
                if name == 'after' and schema.get('type') == 'string':
                    schema['maxLength'] = 36
                if name == 'Idempotency-Key':
                    schema.update(minLength=1, maxLength=100)
                p['example'] = schema.get('default', sample(schema, schemas, name))
                if name == 'beforeAt':
                    schema.pop('format', None)
                    p['example'] = '2030-06-01T01:00:00'
                if name == 'beforeId':
                    schema.update(minLength=1, maxLength=36)
                    p['example'] = ID
                if name == 'spaceIds':
                    p['example'] = [ID]
                if p['in'] == 'path' and schema.get('type') == 'string' and not schema.get('enum'):
                    p['example'] = FIELD_EXAMPLES.get(name, ID)
            if cookie_write:
                params = op.setdefault('parameters', params)
                params.append({**browser_write_header, 'required': True} if action == 'browserLogin'
                              else {'$ref': '#/components/parameters/BrowserWrite'})
            for media, content in op.get('requestBody', {}).get('content', {}).items():
                if media != 'application/json':
                    continue
                example = dict(sample(content['schema'], schemas))
                props = schemas[content['schema']['$ref'].rsplit('/', 1)[-1]]['properties']
                if 'contextNodeId' in props:
                    example['contextNodeId'] = ID
                    op['description'] += ' contextNodeId 与兼容用的 actorRole 二选一。' if 'actorRole' in props else ''
                for field in ('level', 'allowed', 'reason'):
                    if field in props:
                        example.setdefault(field, FIELD_EXAMPLES[field])
                if group == 'question' and action == 'state':
                    example['state'] = 'RETIRED'
                if group == 'grading' and action in ('save', 'complete'):
                    example.update(assignmentRevision=1, resultRevision=0,
                                   scores=[{'position': 'text:1', 'leafKey': 'item', 'earnedScore': 1.5}])
                content['example'] = example
            responses = op['responses']
            for response in responses.values():
                formats = response.get('content', {})
                data = formats.pop('*/*', None)
                if data:
                    schema = data['schema']
                    if schema.get('format') == 'byte' and '/attachments/' in path:
                        for mime in ('image/png', 'image/jpeg', 'image/gif', 'image/webp', 'application/pdf'):
                            formats[mime] = {'schema': {'type': 'string', 'format': 'binary'}}
                    else:
                        if action == 'archivedBody':
                            schema = {'oneOf': [ref('exam.GradingModel.View'), ref('paper.PaperSnapshotModel.View'),
                                               {'type': 'object', 'additionalProperties': ref('exam.AttemptModel.Answer')}]}
                        formats['application/json'] = {'schema': schema}
            if group == 'platform-resource' and action == 'attachment':
                responses['200']['content'] = {'application/octet-stream': {'schema': {'type': 'string', 'format': 'binary'}}}
            if group == 'platform-resource' and action == 'visibility':
                responses.pop('200', None)
                responses['204'] = {'description': '公开状态已更新'}
            success = responses.get('200', {}).get('content', {}).get('application/json')
            if success is not None:
                if group == 'organization' and action == 'account':
                    success['example'] = {'id': ID}
                elif group == 'organization' and action == 'lookupAccount':
                    success['example'] = {'id': ID, 'login': 'demo-examinee'}
                elif group == 'organization' and action == 'platformAccess':
                    success['example'] = {'accountId': ID, 'login': 'demo-platform-admin', 'platformAdmin': True}
                elif group == 'organization' and action == 'organizations':
                    success['example'] = [{'id': ID, 'name': '示例机构', 'rootNodeId': ID, 'policyRevision': 3}]
                elif group == 'grading' and action == 'policy':
                    success['example'] = {'mode': 'SCORE', 'revision': 1}
                elif group == 'learning' and action == 'feedback':
                    success['example'] = {'solution': {'optionId': 'a'}, 'analysis': '2 能被 2 整除'}
            if group == 'organization' and action == 'reclaimOwnBinding':
                responses.pop('200', None)
                responses['204'] = {'description': '绑定已确认，等待机构恢复人员资格'}
            codes = ['400', '404'] + ([] if public else ['401', '403'])
            if group == 'session':
                codes = {
                    'login': ['400', '401'],
                    'browserLogin': ['400', '401', '403'],
                    'browserSession': ['401'],
                    'session': ['401'],
                    'select': ['400', '401', '403', '409'],
                    'clearOrganization': ['401', '403', '409'],
                    'logout': ['401', '403'],
                    'logoutAll': ['401', '403', '409'],
                    'changePassword': ['400', '401', '403', '409'],
                }[action]
                if success is not None:
                    expires = '2026-11-19T12:00:00Z'
                    if action == 'login':
                        success['example'] = {'tokenType': 'Bearer', 'accessToken': 'example-token',
                                              'expiresAt': expires, 'accountId': ID}
                    elif action == 'browserSession':
                        success['example'] = {'accountId': ID, 'login': 'demo-examinee', 'platformAdmin': False,
                                              'expiresAt': expires, 'organization': None}
                    else:
                        success['example'] = {'accountId': ID, 'orgId': ID, 'memberId': ID,
                                              'expiresAt': expires}
                responses['503'] = {'description': 'Redis 登录状态暂不可用'}
                if action in ('login', 'browserLogin'):
                    responses['429'] = {'$ref': '#/components/responses/429'}
                if action in ('browserLogin', 'logout', 'logoutAll', 'changePassword', 'clearOrganization'):
                    responses.pop('200', None)
                    responses['204'] = {'description': '完成'}
                if action in ('browserLogin', 'logout', 'logoutAll', 'changePassword'):
                    responses['204']['headers'] = {
                        'Set-Cookie': {'description': '浏览器登录时写入会话，退出或改密时清除浏览器会话。',
                                       'schema': {'type': 'string'}}}
            if method != 'get' and group != 'session':
                codes.append('409')
            if group == 'classroom-quiz' and action == 'wrongItems':
                codes.append('409')
            if group == 'learning':
                codes.extend(['410', '413', '429'])
            if action == 'upload' or (group == 'platform-resource' and action == 'create'):
                codes.append('413')
            for code in codes:
                responses.setdefault(code, {'$ref': '#/components/responses/' + code})
            for response in responses.values():
                if '$ref' not in response:
                    response.setdefault('headers', {})['X-Request-Id'] = request_header
    return doc

if __name__ == '__main__':
    source, destination = map(Path, sys.argv[1:])
    data = export(json.loads(source.read_text()))
    destination.parent.mkdir(parents=True, exist_ok=True)
    destination.write_text(json.dumps(data, indent=2, ensure_ascii=False, sort_keys=True) + '\n')
