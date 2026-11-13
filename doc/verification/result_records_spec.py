"""Finite checks for lightweight learning, personal results and correction tasks.

Flags for authority/space access represent already validated relations, not client input.
No application, storage cleanup, or multi-tenant service is implemented here.
"""
from copy import deepcopy
from decimal import Decimal
import unittest
from exam_business_spec import can_grade, score


def compact_learning(session):
    fields = ('id', 'orgId', 'ownerMemberRef', 'mode', 'startedAt', 'finishedAt',
              'maxScore', 'partialTotal', 'total', 'gradingState')
    item_fields = ('itemId', 'order', 'questionId', 'versionId', 'sourceRefId', 'spaceId',
                   'maxScore', 'earnedScore', 'gradingState', 'gradingMethod')
    result = {k: deepcopy(session[k]) for k in fields if k in session}
    result['items'] = [{k: deepcopy(item[k]) for k in item_fields if k in item}
                       for item in session['items']]
    result['itemCount'] = len(result['items'])
    return result


def own_learning_record(record, org, member, active=True):
    return active and record['orgId'] == org and record['ownerMemberRef'] == member


def archived_result_allowed(result, org, member, entry=None, space_read=False, active=True):
    if not active or result['orgId'] != org or not result['valid']:
        return False
    personal = (entry is not None and entry['orgId'] == org
                and entry['ownerMemberRef'] == member == result['ownerMemberRef']
                and entry['resultId'] == result['id'])
    return bool(personal or space_read)


def record_visible(record, org, member, active=True):
    return active and record['orgId'] == org and member in record['participants']


def complete(task, result, records, actor, expected_revision, new_scores, reason,
             qualified=True, in_scope=True, archived_read=False, expected_task_revision=1):
    if task['status'] != 'ACTIVE' or task['resultId'] != result['id'] or not result['valid']:
        raise PermissionError('inactive or unrelated task')
    if not can_grade(actor, task['grader'], task['revision'], expected_task_revision,
                     result['revision'], expected_revision, qualified, in_scope,
                     business_held=not result['archived'], correction=task['kind'] == 'CORRECTION',
                     archived_read=archived_read):
        raise PermissionError('invalid grading basis')
    if actor == result['ownerMemberRef']:
        raise PermissionError('cannot grade own formal result')
    if task['kind'] == 'CORRECTION' and not reason.strip():
        raise ValueError('reason required')
    if not set(new_scores) <= result['maxScores'].keys():
        raise ValueError('foreign item')
    evaluated = {k: score(v, result['maxScores'][k]) for k, v in new_scores.items()}
    # All validation above is done before any mutation.
    updated = dict(result['scores']); updated.update(evaluated)
    if set(updated) != set(result['maxScores']):
        raise ValueError('incomplete final result')
    revision = result['revision'] + 1
    record = {'orgId': result['orgId'], 'resultId': result['id'], 'taskId': task['id'],
              'submittedResultRevision': revision, 'participants': {actor, task['organizer']},
              'kind': task['kind']}
    result['scores'] = updated; result['revision'] = revision
    result['total'] = sum(updated.values(), Decimal('0'))
    task['status'] = 'COMPLETED'; records.append(record)


class ResultRecordsTests(unittest.TestCase):
    def setUp(self):
        self.result = {'id': 'r', 'orgId': 'o', 'ownerMemberRef': 'student', 'valid': True,
                       'archived': True, 'revision': 1, 'maxScores': {'i': '10'},
                       'scores': {'i': Decimal('5')}, 'total': Decimal('5')}
        self.entry = {'orgId': 'o', 'ownerMemberRef': 'student', 'resultId': 'r'}
        self.task = {'id': 't', 'organizer': 'organizer', 'grader': 'teacher', 'resultId': 'r',
                     'kind': 'CORRECTION', 'revision': 1, 'status': 'ACTIVE'}

    def test_learning_compaction_keeps_scores_refs_not_bodies(self):
        session = {'id': 'l', 'orgId': 'o', 'ownerMemberRef': 'student', 'total': '4',
                   'answers': 'secret input', 'snapshot': 'full body', 'attachments': ['file'],
                   'items': [{'itemId': 'i', 'questionId': 'q', 'versionId': 'v', 'sourceRefId': 'ref',
                              'maxScore': '5', 'earnedScore': '4', 'answer': 'input',
                              'solution': 'key', 'body': 'question', 'attachments': ['file']} ]}
        compact = compact_learning(session)
        self.assertEqual(compact['items'][0], {'itemId': 'i', 'questionId': 'q', 'versionId': 'v',
                                             'sourceRefId': 'ref', 'maxScore': '5', 'earnedScore': '4'})
        self.assertFalse({'answers', 'snapshot', 'attachments'} & compact.keys())
        self.assertIn('answers', session)

    def test_learning_ungraded_is_null_not_zero(self):
        compact = compact_learning({'items': [{'earnedScore': None, 'gradingState': 'UNAVAILABLE'}], 'total': None})
        self.assertIsNone(compact['total']); self.assertIsNone(compact['items'][0]['earnedScore'])

    def test_learning_history_uses_org_identity_not_learning_capability(self):
        record = {'orgId': 'o', 'ownerMemberRef': 'student'}
        self.assertTrue(own_learning_record(record, 'o', 'student'))
        self.assertFalse(own_learning_record(record, 'other_org', 'student'))
        self.assertFalse(own_learning_record(record, 'o', 'other'))
        self.assertFalse(own_learning_record(record, 'o', 'student', active=False))

    def test_owner_can_read_archived_result_without_space_permission(self):
        self.assertTrue(archived_result_allowed(self.result, 'o', 'student', self.entry))

    def test_forged_or_cross_org_personal_entry_rejected(self):
        wrong = dict(self.entry, resultId='other_result')
        self.assertFalse(archived_result_allowed(self.result, 'o', 'student', wrong))
        self.assertFalse(archived_result_allowed(self.result, 'o', 'other', self.entry))
        self.assertFalse(archived_result_allowed(self.result, 'other_org', 'student', self.entry, space_read=True))

    def test_personal_entry_cannot_resurrect_invalid_resource(self):
        self.result['valid'] = False
        self.assertFalse(archived_result_allowed(self.result, 'o', 'student', self.entry, space_read=True))

    def test_other_reader_needs_space_not_completed_record(self):
        record = {'orgId': 'o', 'participants': {'teacher', 'organizer'}, 'resultId': 'r'}
        self.assertTrue(record_visible(record, 'o', 'teacher'))
        self.assertFalse(archived_result_allowed(self.result, 'o', 'teacher'))
        self.assertTrue(archived_result_allowed(self.result, 'o', 'teacher', space_read=True))

    def test_record_history_checks_participant_and_active_org(self):
        record = {'orgId': 'o', 'participants': {'teacher', 'organizer'}}
        self.assertTrue(record_visible(record, 'o', 'organizer'))
        self.assertFalse(record_visible(record, 'o', 'stranger'))
        self.assertFalse(record_visible(record, 'o', 'teacher', active=False))

    def test_archived_correction_updates_same_result_and_closes_task(self):
        records = []
        complete(self.task, self.result, records, 'teacher', 1, {'i': '7'}, '改正漏记分', archived_read=True)
        self.assertEqual((self.result['id'], self.result['revision'], self.result['total']), ('r', 2, Decimal('7')))
        self.assertEqual(records[0]['resultId'], self.entry['resultId'])
        self.assertEqual(self.task['status'], 'COMPLETED')

    def test_new_correction_preserves_previous_completed_record(self):
        records = []
        complete(self.task, self.result, records, 'teacher', 1, {'i': '7'}, '第一次', archived_read=True)
        second = dict(self.task, id='t2', status='ACTIVE', grader='other_teacher')
        complete(second, self.result, records, 'other_teacher', 2, {'i': '8'}, '第二次', archived_read=True)
        self.assertEqual([r['submittedResultRevision'] for r in records], [2, 3])
        self.assertEqual({r['resultId'] for r in records}, {'r'})

    def test_completed_task_cannot_write_again(self):
        records = []
        complete(self.task, self.result, records, 'teacher', 1, {'i': '7'}, 'reason', archived_read=True)
        with self.assertRaises(PermissionError):
            complete(self.task, self.result, records, 'teacher', 2, {'i': '8'}, 'again', archived_read=True)
        self.assertEqual(len(records), 1)

    def test_reassigned_task_rejects_stale_revision_without_mutation(self):
        self.task['revision'] = 2
        before = deepcopy((self.task, self.result)); records = []
        with self.assertRaises(PermissionError):
            complete(self.task, self.result, records, 'teacher', 1, {'i': '7'}, 'reason',
                     archived_read=True, expected_task_revision=1)
        self.assertEqual((self.task, self.result), before)
        self.assertEqual(records, [])

    def test_archive_space_permission_alone_does_not_allow_normal_grading(self):
        self.task['kind'] = 'NORMAL'
        with self.assertRaises(PermissionError):
            complete(self.task, self.result, [], 'teacher', 1, {'i': '7'}, 'reason', archived_read=True)

    def test_archived_correction_requires_current_read_and_grade(self):
        for kwargs in ({}, {'archived_read': True, 'qualified': False}, {'archived_read': True, 'in_scope': False}):
            with self.subTest(kwargs=kwargs), self.assertRaises(PermissionError):
                complete(self.task, self.result, [], 'teacher', 1, {'i': '7'}, 'reason', **kwargs)

    def test_stale_or_invalid_correction_leaves_result_and_record_unchanged(self):
        for revision, values, reason in ((0, {'i': '7'}, 'reason'), (1, {'i': '11'}, 'reason'),
                                          (1, {'foreign': '1'}, 'reason'), (1, {'i': '7'}, '')):
            before = deepcopy((self.task, self.result)); records = []
            with self.subTest(revision=revision, values=values, reason=reason), self.assertRaises((PermissionError, ValueError)):
                complete(self.task, self.result, records, 'teacher', revision, values, reason, archived_read=True)
            self.assertEqual((self.task, self.result), before); self.assertEqual(records, [])


if __name__ == '__main__':
    unittest.main(verbosity=2)
