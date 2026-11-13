"""v0.5 business contract probes; pure finite model, not application tests."""
from copy import deepcopy
from dataclasses import dataclass, field
from datetime import datetime, timedelta, timezone
from decimal import Decimal, InvalidOperation
from itertools import permutations, product
import random
import unittest


def score(value, maximum=None):
    if not isinstance(value, (str, Decimal)):
        raise ValueError('decimal string required')
    try:
        result = Decimal(value)
    except InvalidOperation as exc:
        raise ValueError('invalid decimal') from exc
    if not result.is_finite() or result < 0 or result.as_tuple().exponent < -2:
        raise ValueError('invalid score')
    if maximum is not None and result > score(maximum):
        raise ValueError('score exceeds maximum')
    return result


def exact_choice(answer, correct, options, maximum, multiple=False):
    limit = score(maximum)
    if answer is None:
        return Decimal('0')
    if multiple:
        if not isinstance(answer, list) or any(not isinstance(x, str) for x in answer):
            raise ValueError('invalid choices')
        if len(set(answer)) != len(answer) or not set(answer) <= set(options):
            raise ValueError('unknown or duplicate choice')
        return limit if set(answer) == set(correct) else Decimal('0')
    if answer not in options:
        raise ValueError('unknown choice')
    return limit if answer == correct else Decimal('0')


def assemble(rules, fixed=(), seed=0):
    """rules = [(set(logical_question_ids), count), ...]; all or raise."""
    if len(fixed) != len(set(fixed)):
        raise ValueError('duplicate fixed questions')
    rng = random.Random(seed)
    slots = []
    for candidates, count in rules:
        if type(count) is not int or count < 0:
            raise ValueError('invalid quantity')
        available = sorted(set(candidates) - set(fixed))
        for _ in range(count):
            order = available.copy(); rng.shuffle(order)
            slots.append(order)
    by_question = {}

    def assign(slot, visited):
        for q in slots[slot]:
            if q in visited:
                continue
            visited.add(q)
            if q not in by_question or assign(by_question[q], visited):
                by_question[q] = slot
                return True
        return False

    for slot in range(len(slots)):
        if not assign(slot, set()):
            raise ValueError('ASSEMBLY_UNSATISFIABLE')
    result = [None] * len(slots)
    for q, slot in by_question.items():
        result[slot] = q
    return result


def deadline(window_start, window_end, started, duration):
    if not (window_start < window_end and duration > timedelta(0)
            and window_start <= started < window_end):
        raise ValueError('invalid start')
    return min(started + duration, window_end)


@dataclass
class Attempt:
    due: datetime
    items: frozenset
    answers: dict = field(default_factory=dict)
    revision: int = 0
    state: str = 'IN_PROGRESS'
    receipts: dict = field(default_factory=dict)

    def validate_write(self, now, expected, answers, authorized):
        if not authorized:
            raise PermissionError('not current candidate')
        if self.state != 'IN_PROGRESS' or now >= self.due:
            raise ValueError('INVALID_STATE')
        if expected != self.revision:
            raise ValueError('REVISION_CONFLICT')
        if not set(answers) <= self.items:
            raise ValueError('wrong snapshot item')

    def save(self, now, expected, answers, authorized=True):
        self.validate_write(now, expected, answers, authorized)
        self.answers.update(deepcopy(answers)); self.revision += 1

    def submit(self, now, expected, answers, key, authorized=True):
        if not authorized:
            raise PermissionError('not current candidate')
        payload = (expected, deepcopy(answers))
        if key in self.receipts:
            old, receipt = self.receipts[key]
            if old != payload:
                raise ValueError('IDEMPOTENCY_CONFLICT')
            return receipt
        self.validate_write(now, expected, answers, authorized)
        self.answers.update(deepcopy(answers)); self.revision += 1
        self.state = 'SUBMITTED'
        receipt = (self.state, self.revision)
        self.receipts[key] = (payload, receipt)
        return receipt

    def settle(self, now):
        if now >= self.due and self.state == 'IN_PROGRESS':
            self.state = 'AUTO_SUBMITTED'; self.revision += 1


def can_grade(actor, current_grader, assignment_revision, supplied_assignment_revision,
              result_revision, supplied_result_revision, qualified=True, in_scope=True,
              business_held=True, cancelled=False, correction=False, archived_read=False):
    stage_allowed = business_held or (correction and archived_read)
    return (actor == current_grader and qualified and in_scope and stage_allowed and not cancelled
            and assignment_revision == supplied_assignment_revision
            and result_revision == supplied_result_revision)


class BusinessContractTests(unittest.TestCase):
    def setUp(self):
        self.start = datetime(2026, 11, 13, 1, tzinfo=timezone.utc)
        self.end = self.start + timedelta(hours=2)

    def test_matching_resolves_overlapping_rules(self):
        for seed in range(10):
            self.assertEqual(assemble([({'q1', 'q2'}, 1), ({'q1'}, 1)], seed=seed), ['q2', 'q1'])

    def test_matching_deduplicates_and_excludes_fixed(self):
        result = assemble([({'q1', 'q2', 'q3'}, 2)], fixed=('q1',))
        self.assertEqual(set(result), {'q2', 'q3'})

    def test_matching_failure_does_not_mutate_input(self):
        rules = [({'q1'}, 1), ({'q1'}, 1)]; before = deepcopy(rules)
        with self.assertRaises(ValueError): assemble(rules)
        self.assertEqual(rules, before)

    def test_matching_seed_reproduces_result(self):
        rules = [({'q1', 'q2', 'q3', 'q4'}, 3)]
        self.assertEqual(assemble(rules, seed=42), assemble(rules, seed=42))

    def test_small_matching_feasibility_against_exhaustive_oracle(self):
        questions = ('q1', 'q2', 'q3')
        subsets = [{q for i, q in enumerate(questions) if mask & (1 << i)} for mask in range(8)]
        for pools in product(subsets, repeat=3):
            feasible = any(all(q in pools[i] for i, q in enumerate(order)) for order in permutations(questions))
            rules = [(pool, 1) for pool in pools]
            with self.subTest(pools=pools):
                if not feasible:
                    with self.assertRaises(ValueError): assemble(rules, seed=17)
                else:
                    result = assemble(rules, seed=17)
                    self.assertEqual(len(set(result)), 3)
                    self.assertTrue(all(q in pools[i] for i, q in enumerate(result)))

    def test_invalid_fixed_or_quantity_rejected(self):
        with self.assertRaises(ValueError): assemble([], fixed=('q1', 'q1'))
        with self.assertRaises(ValueError): assemble([({'q1'}, -1)])

    def test_deadline_clipped_by_exam_end(self):
        self.assertEqual(deadline(self.start, self.end, self.start + timedelta(minutes=90), timedelta(hours=1)), self.end)

    def test_regular_deadline(self):
        started = self.start + timedelta(minutes=20)
        self.assertEqual(deadline(self.start, self.end, started, timedelta(hours=1)), started + timedelta(hours=1))

    def test_cannot_start_at_end_or_before_start(self):
        for at in (self.start - timedelta(seconds=1), self.end):
            with self.assertRaises(ValueError): deadline(self.start, self.end, at, timedelta(hours=1))

    def test_deadline_rejects_new_answers_without_scheduler(self):
        a = Attempt(self.end, frozenset({'i1'}))
        with self.assertRaises(ValueError): a.save(self.end, 0, {'i1': 'late'})
        self.assertEqual(a.answers, {})

    def test_stale_save_keeps_existing_answer(self):
        a = Attempt(self.end, frozenset({'i1'})); a.save(self.start, 0, {'i1': 'first'})
        with self.assertRaises(ValueError): a.save(self.start, 0, {'i1': 'stale'})
        self.assertEqual(a.answers, {'i1': 'first'})

    def test_foreign_item_rejects_whole_batch(self):
        a = Attempt(self.end, frozenset({'i1'}))
        with self.assertRaises(ValueError): a.save(self.start, 0, {'i1': 'ok', 'foreign': 'bad'})
        self.assertEqual(a.answers, {})

    def test_submit_retry_after_deadline_returns_same_receipt(self):
        a = Attempt(self.end, frozenset({'i1'}))
        receipt = a.submit(self.start, 0, {'i1': 'answer'}, 'key')
        self.assertEqual(a.submit(self.end, 0, {'i1': 'answer'}, 'key'), receipt)
        self.assertEqual(a.revision, 1)

    def test_submit_key_cannot_replace_payload(self):
        a = Attempt(self.end, frozenset({'i1'})); a.submit(self.start, 0, {'i1': 'first'}, 'key')
        with self.assertRaises(ValueError): a.submit(self.start, 0, {'i1': 'changed'}, 'key')
        self.assertEqual(a.answers['i1'], 'first')

    def test_receipt_does_not_bypass_current_identity_check(self):
        a = Attempt(self.end, frozenset({'i1'})); a.submit(self.start, 0, {}, 'key')
        with self.assertRaises(PermissionError): a.submit(self.start, 0, {}, 'key', authorized=False)

    def test_late_save_after_submit_rejected(self):
        a = Attempt(self.end, frozenset({'i1'})); a.submit(self.start, 0, {}, 'key')
        with self.assertRaises(ValueError): a.save(self.start, 1, {'i1': 'changed'})

    def test_auto_submit_is_once_and_keeps_last_saved(self):
        a = Attempt(self.end, frozenset({'i1'})); a.save(self.start, 0, {'i1': 'saved'})
        a.settle(self.end); a.settle(self.end)
        self.assertEqual((a.state, a.revision, a.answers), ('AUTO_SUBMITTED', 2, {'i1': 'saved'}))

    def test_invalid_scores_rejected(self):
        for value in ('NaN', 'Infinity', '-1', '0.001', 0.1, True, 'abc'):
            with self.assertRaises(ValueError): score(value, '10')
        with self.assertRaises(ValueError): score('10.01', '10')

    def test_decimal_total_has_no_binary_rounding(self):
        self.assertEqual(score('0.10') + score('0.20'), Decimal('0.30'))

    def test_choice_scoring_and_unknown_ids(self):
        self.assertEqual(exact_choice('a', 'a', ['a', 'b'], '2.50'), Decimal('2.50'))
        self.assertEqual(exact_choice(None, 'a', ['a', 'b'], '2.50'), 0)
        with self.assertRaises(ValueError): exact_choice('foreign', 'a', ['a', 'b'], '2.50')

    def test_multiple_choice_is_exact_set_not_order(self):
        self.assertEqual(exact_choice(['b', 'a'], ['a', 'b'], ['a', 'b', 'c'], '4', True), 4)
        self.assertEqual(exact_choice(['a'], ['a', 'b'], ['a', 'b', 'c'], '4', True), 0)
        with self.assertRaises(ValueError): exact_choice(['a', 'a'], ['a'], ['a', 'b'], '4', True)

    def test_reassignment_rejects_old_writer_even_if_result_revision_same(self):
        self.assertFalse(can_grade('old', 'new', 2, 1, 7, 7))
        self.assertTrue(can_grade('new', 'new', 2, 2, 7, 7))

    def test_grade_requires_current_relation_and_state(self):
        for options in ({'qualified': False}, {'in_scope': False}, {'business_held': False}, {'cancelled': True}):
            self.assertFalse(can_grade('t', 't', 1, 1, 7, 7, **options))
        self.assertFalse(can_grade('t', 't', 1, 1, 8, 7))


if __name__ == '__main__':
    unittest.main(verbosity=2)
