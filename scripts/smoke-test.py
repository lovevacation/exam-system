#!/usr/bin/env python3
"""Run the packaged server across restarts against one temporary file database.
Usage: JAVA=/path/to/java python3 scripts/smoke-test.py
No existing database or fixed bootstrap credentials are used.
"""
from concurrent.futures import ThreadPoolExecutor
from contextlib import ExitStack
import argparse
from smoke_services import start_services, stop_process
from datetime import datetime, timedelta, timezone
import base64
import json
from math import ceil
import os
from pathlib import Path
import secrets
import socket
import subprocess
import tempfile
from threading import Barrier
import time
import urllib.request
import urllib.error

ROOT = Path(__file__).resolve().parents[1]
JAR = ROOT / 'es-manage/target/es-manage-0.0.1-SNAPSHOT.jar'
parser = argparse.ArgumentParser()
parser.add_argument('--services', action='store_true', help='Run four service jars behind Caddy')
parser.add_argument('--mysql', action='store_true', help='Use a disposable MySQL 8.4 Docker container')
parser.add_argument('--concurrency', action='store_true', help='Run synchronized HTTP races for save, submit and reassignment')
parser.add_argument('--load-users', type=int, default=0, metavar='N',
                    help='Also exercise a synchronized start, save and deadline for 1–64 candidates')
args = parser.parse_args()
if not 0 <= args.load_users <= 64:
    parser.error('--load-users expects 0–64 candidates')
assert args.services or JAR.exists(), 'Run ./mvnw package first'

def simultaneous_requests(operations):
    barrier = Barrier(len(operations))

    def send(operation):
        barrier.wait(timeout=10)
        try:
            return 200, operation()
        except urllib.error.HTTPError as error:
            with error:
                return error.code, error.read().decode('utf-8', errors='replace')

    with ThreadPoolExecutor(max_workers=len(operations)) as workers:
        return list(workers.map(send, operations))


def exercise_concentrated_exam(request, org, node, snapshot, platform_secret, admin_secret, users):
    base = '/organizations/' + org['id']
    root = org['rootNodeId']
    admin = 'org-admin'
    role = request(base + '/roles', admin, admin_secret,
                   {'contextNodeId': root, 'nodeId': node, 'name': 'Concentrated exam candidates'})['id']
    logins = [f'load-candidate-{index + 1}' for index in range(users)]
    for login in logins:
        account = request('/platform/accounts', 'platform', platform_secret,
                          {'login': login, 'password': admin_secret})['id']
        member = request(base + '/members', admin, admin_secret,
                         {'contextNodeId': root, 'accountId': account, 'name': login})['id']
        request(base + f'/roles/{role}/members/{member}', admin, admin_secret,
                {'contextNodeId': root, 'assigned': True}, method='PUT')

    exams = base + '/exams'
    now = datetime.now(timezone.utc).replace(tzinfo=None, microsecond=0)
    start = now + timedelta(seconds=5)
    end = start + timedelta(seconds=20)
    exam = request(exams, admin, admin_secret, {'contextId': node, 'config': {
        'title': 'Concentrated exam', 'snapshotId': snapshot,
        'startAt': start.isoformat(), 'endAt': end.isoformat(), 'durationMinutes': 2,
        'selectors': [{'nodeId': node, 'roleId': role}],
    }}, request_key='concentrated-exam')
    path = exams + '/' + exam['id']
    preview = request(path + '/candidate-preview', admin, admin_secret, {'revision': 0})
    assert preview['count'] == users, preview
    request(path + '/publish', admin, admin_secret,
            {'revision': 0, 'expectedRosterDigest': preview['digest']})

    def wait_until(moment):
        now = datetime.now(timezone.utc).replace(tzinfo=None)
        time.sleep(max(0, (moment - now).total_seconds() + .2))

    def wave(label, endpoint, payload, method):
        def run(login):
            started = time.perf_counter()
            reply = request(path + endpoint, login, admin_secret, payload, method=method)
            return reply, (time.perf_counter() - started) * 1000

        started = time.perf_counter()
        responses = simultaneous_requests([lambda login=login: run(login) for login in logins])
        elapsed = time.perf_counter() - started
        errors = [status for status, _ in responses if status != 200]
        assert not errors, (label, errors)
        latencies = sorted(value[1] for _, value in responses)
        print(f'{label}: {users}/{users} HTTP 200, {users / elapsed:.1f} req/s, '
              f'p95 {latencies[ceil(users * .95) - 1]:.0f} ms, max {latencies[-1]:.0f} ms', flush=True)
        return [value[0] for _, value in responses]

    wait_until(start)
    started = wave('Concentrated start', '/attempt/start', {}, 'POST')
    assert all(item['attempt']['revision'] == 0 for item in started)
    saved = wave('Concentrated save', '/attempt/answers',
                 {'revision': 0, 'answers': {'single:1': {'optionId': 'a'}}}, 'PUT')
    assert all(item['accepted'] and item['attempt']['revision'] == 1 for item in saved)
    wait_until(end)
    closed = wave('Writes at the cutoff', '/attempt/answers',
                  {'revision': 1, 'answers': {'single:1': {'optionId': 'b'}}}, 'PUT')
    assert all(not item['accepted'] and item['code'] == 'DEADLINE_PASSED'
               and item['attempt']['state'] == 'AUTO_SUBMITTED' for item in closed)
    results = request(path + '/results?limit=100', admin, admin_secret)['items']
    assert len(results) == users and len({item['candidateId'] for item in results}) == users
    assert all(item['totalScore'] == 2.5 for item in results), results
    print(f'PASS: {users} distinct results, confirmed saves survived the cutoff', flush=True)


with tempfile.TemporaryDirectory(prefix='exam-smoke-') as temporary, ExitStack() as resources:
    with socket.socket() as sock:
        sock.bind(('127.0.0.1', 0))
        port = sock.getsockname()[1]
    password = secrets.token_urlsafe(24)
    admin_password = secrets.token_urlsafe(24)
    env = dict(os.environ, PORT=str(port), EXAM_PLATFORM_LOGIN='platform',
               EXAM_PLATFORM_PASSWORD=password, EXAM_DB_URL='jdbc:h2:file:' + temporary + '/db',
               EXAM_DB_USER='sa', EXAM_DB_PASSWORD='')
    if args.mysql:
        secret = Path(temporary) / 'mysql-password'
        secret.touch(mode=0o600)
        secret.write_text(secrets.token_hex(32))
        container = subprocess.check_output([
            'docker', 'run', '-d', '--rm', '-p', '127.0.0.1::3306',
            '-v', f'{secret}:/run/secrets/mysql:ro', '-e', 'MYSQL_ROOT_PASSWORD_FILE=/run/secrets/mysql',
            '-e', 'MYSQL_DATABASE=exam', 'mysql:8.4'], text=True).strip()
        resources.callback(subprocess.run, ['docker', 'stop', container], stdout=subprocess.DEVNULL)
        for _ in range(120):
            probe = subprocess.run(['docker', 'exec', container, 'mysqladmin', 'ping',
                                    '--protocol=tcp', '-h127.0.0.1'], capture_output=True)
            if probe.returncode == 0:
                break
            time.sleep(.5)
        else:
            raise RuntimeError('MySQL startup timed out')
        db_port = subprocess.check_output(['docker', 'port', container, '3306'], text=True).strip().split(':')[-1]
        env.update(EXAM_DB_URL=f'jdbc:mysql://127.0.0.1:{db_port}/exam?allowPublicKeyRetrieval=true&useSSL=false',
                   EXAM_DB_USER='root', EXAM_DB_PASSWORD=secret.read_text())
    url = f'http://127.0.0.1:{port}/api'

    def request(path, user, secret, body=None, method=None, request_key=None):
        token = base64.b64encode(f'{user}:{secret}'.encode()).decode()
        req = urllib.request.Request(url + path, headers={'Authorization': 'Basic ' + token,
                                     'Content-Type': 'application/json'},
                                     data=None if body is None else json.dumps(body).encode(), method=method)
        if request_key:
            req.add_header("Idempotency-Key", request_key)
        with urllib.request.urlopen(req, timeout=5) as response:
            value = response.read()
            return json.loads(value) if value else None

    def start(log):
        with ExitStack() as cleanup:
            if args.services:
                endpoints = start_services(ROOT, temporary, env, log, cleanup)
            else:
                process = subprocess.Popen([os.environ.get('JAVA', 'java'), '-jar', str(JAR)],
                                           cwd=temporary, env=env, stdout=log, stderr=log)
                cleanup.callback(stop_process, process)
            for _ in range(120):
                if not args.services and process.poll() is not None:
                    raise RuntimeError('Server exited before startup')
                try:
                    request('/platform/accounts', 'platform', password,
                            {'login': 'readiness-' + secrets.token_hex(4), 'password': admin_password})
                    break
                except (OSError, urllib.error.URLError):
                    time.sleep(.25)
            else:
                raise RuntimeError('Server startup timed out')
            if args.services:
                # Authenticated POST with a missing payload returns 400 only from the owner.
                token = base64.b64encode(f'platform:{password}'.encode()).decode()
                for key, endpoint in endpoints.items():
                    probe = urllib.request.Request(endpoint + '/platform/accounts', method='POST',
                                                   headers={'Authorization': 'Basic ' + token})
                    try:
                        urllib.request.urlopen(probe, timeout=5).close()
                    except urllib.error.HTTPError as error:
                        assert error.code == (400 if key == 'ORG' else 404), (key, error.code)
                    else:
                        raise AssertionError(f'Unexpected response from {key}')
            return cleanup.pop_all()

    with open(temporary + '/server.log', 'w+') as log:
        process = None
        try:
            process = start(log)
            account = request('/platform/accounts', 'platform', password,
                              {'login': 'org-admin', 'password': admin_password})['id']
            org = request('/platform/organizations', 'platform', password,
                          {'name': 'Smoke institution', 'accountId': account})
            original = request('/organizations/' + org['id'], 'org-admin', admin_password)
            role = original['roles'][0]['id']
            space = request('/organizations/' + org['id'] + '/spaces', 'org-admin', admin_password,
                            {'actorRole': role, 'name': 'Persistent space'})['id']
            request('/organizations/' + org['id'] + '/spaces/' + space, 'org-admin', admin_password,
                    {'revision': 0, 'name': 'Public space', 'description': 'Persisted description',
                     'status': 'ACTIVE', 'publicRead': True}, method='PUT')
            request('/organizations/' + org['id'] + '/spaces/' + space + '/directories',
                    'org-admin', admin_password, {'name': 'Persistent directory'})
            node = request('/organizations/' + org['id'] + '/nodes', 'org-admin', admin_password,
                           {'actorRole': role, 'parentId': org['rootNodeId'], 'name': 'Class'})['id']
            inherited_role = request('/organizations/' + org['id'] + '/roles', 'org-admin', admin_password,
                                     {'actorRole': role, 'nodeId': node, 'parentRoleId': role,
                                      'name': 'Inherited classification'})['id']
            request('/organizations/' + org['id'] + '/roles/' + inherited_role + '/capabilities/EXAM_ORGANIZE',
                    'org-admin', admin_password, {'actorRole': role, 'allowed': True}, method='PUT')
            request('/organizations/' + org['id'] + '/nodes/' + node + '/members/' + original['members'][0]['id'],
                    'org-admin', admin_password, {'actorRole': role, 'assigned': True}, method='PUT')
            question_draft = request('/organizations/' + org['id'] + '/question-drafts',
                                     'org-admin', admin_password,
                                     {'targetSpaceId': space, 'type': 'SINGLE'},
                                     request_key=secrets.token_hex(16))
            png = bytes([137,80,78,71,13,10,26,10,1,2,3])
            boundary = 'exam-' + secrets.token_hex(12)
            multipart = (f'--{boundary}\r\nContent-Disposition: form-data; name="revision"\r\n\r\n0\r\n'
                         f'--{boundary}\r\nContent-Disposition: form-data; name="purpose"\r\n\r\nBODY\r\n'
                         f'--{boundary}\r\nContent-Disposition: form-data; name="file"; filename="body.png"\r\n'
                         'Content-Type: image/png\r\n\r\n').encode() + png + f'\r\n--{boundary}--\r\n'.encode()
            upload_url = url + '/organizations/' + org['id'] + '/question-drafts/' + question_draft['id'] + '/attachments'
            upload_request = urllib.request.Request(upload_url, data=multipart,
                             headers={'Authorization': 'Basic ' + base64.b64encode(f'org-admin:{admin_password}'.encode()).decode(),
                                      'Content-Type': 'multipart/form-data; boundary=' + boundary})
            with urllib.request.urlopen(upload_request, timeout=5) as response:
                attachment = json.load(response)
            content = {'type': 'SINGLE', 'title': 'Persistent question', 'tags': ['smoke'],
                       'body': {'text': 'Choose one', 'options': [{'id': 'a', 'text': 'A'}, {'id': 'b', 'text': 'B'}],
                                'attachments': [attachment['id']]},
                       'solution': {'optionId': 'a'}, 'analysis': 'private explanation'}
            draft_url = '/organizations/' + org['id'] + '/question-drafts/' + question_draft['id']
            request(draft_url, 'org-admin', admin_password, {'revision': 0, 'content': content}, method='PUT')
            completed = request(draft_url + '/complete', 'org-admin', admin_password, {'revision': 1})
            second_draft = request('/organizations/' + org['id'] + '/question-drafts',
                                   'org-admin', admin_password, {'targetSpaceId': space, 'type': 'SINGLE'},
                                   request_key=secrets.token_hex(16))
            second_content = dict(content, title='Random candidate', body=dict(content['body'], attachments=[]))
            second_url = '/organizations/' + org['id'] + '/question-drafts/' + second_draft['id']
            request(second_url, 'org-admin', admin_password, {'revision': 0, 'content': second_content}, method='PUT')
            second_question = request(second_url + '/complete', 'org-admin', admin_password, {'revision': 1})
            paper = request('/organizations/' + org['id'] + '/papers', 'org-admin', admin_password,
                            {'title': 'Persistent paper'}, request_key=secrets.token_hex(16))
            paper_url = '/organizations/' + org['id'] + '/papers/' + paper['id']
            structure = {'sources': [{'spaceId': space}],
                         'sections': [{'id': 'section', 'title': 'Section', 'groups': [
                             {'id': 'single', 'type': 'SINGLE', 'count': 2, 'maxScore': '2.50', 'tags': ['smoke']}]}]}
            request(paper_url + '/structure', 'org-admin', admin_password,
                    {'revision': 0, 'title': 'Persistent paper', 'structure': structure}, method='PUT')
            request(paper_url + '/items/single:1', 'org-admin', admin_password,
                    {'revision': 1, 'spaceId': space, 'refId': completed['refId'], 'versionId': completed['versionId']}, method='PUT')
            preview = request(paper_url + '/fill-preview', 'org-admin', admin_password, {'revision': 2, 'seed': 123})
            assert preview['feasible'] is True and preview['pendingCount'] == 1
            filled = request(paper_url + '/fill', 'org-admin', admin_password,
                             {'revision': 2, 'seed': 123, 'expectedPoolDigest': preview['poolDigest']})
            assert filled['selections']['single:1']['questionId'] == completed['questionId']
            assert filled['selections']['single:1']['locked'] is True
            assert filled['selections']['single:2']['questionId'] == second_question['questionId']
            editor = request(paper_url + '/snapshot-draft', 'org-admin', admin_password)
            assert editor['revision'] == 3
            saved_snapshot = request(paper_url + '/snapshots', 'org-admin', admin_password, editor)
            assert saved_snapshot['snapshotNo'] == 1
            assert saved_snapshot['body']['items'][0]['content']['title'] == 'Persistent question'
            exam_base = '/organizations/' + org['id'] + '/exams'
            contexts = request(exam_base + '/contexts', 'org-admin', admin_password)
            assert any(context['id'] == node and len(context['path']) > 1 for context in contexts)
            choices = request(exam_base + '/contexts/' + node + '/snapshots', 'org-admin', admin_password)
            assert any(c['id'] == saved_snapshot['id'] for c in choices['items'])
            snapshot_preview = request(exam_base + '/contexts/' + node + '/snapshots/' + saved_snapshot['id'],
                                       'org-admin', admin_password)
            assert snapshot_preview == saved_snapshot
            coordinates = request(exam_base + '/contexts/' + node + '/people-coordinates', 'org-admin', admin_password)
            assert any(c['roleId'] == inherited_role for c in coordinates['items'])
            utc_now = datetime.now(timezone.utc).replace(tzinfo=None)
            exam = request(exam_base, 'org-admin', admin_password,
                           {'contextId': node, 'config': {'title': 'Persistent exam', 'snapshotId': saved_snapshot['id'],
                            'startAt': (utc_now + timedelta(seconds=4)).isoformat(timespec='seconds'),
                            'endAt': (utc_now + timedelta(minutes=3)).isoformat(timespec='seconds'),
                            'durationMinutes': 60, 'selectors': [{'nodeId': node, 'roleId': inherited_role}]}},
                           request_key=secrets.token_hex(16))
            exam_url = exam_base + '/' + exam['id']
            roster_preview = request(exam_url + '/candidate-preview', 'org-admin', admin_password, {'revision': 0})
            assert roster_preview['count'] == 1
            published_exam = request(exam_url + '/publish', 'org-admin', admin_password,
                                     {'revision': 0, 'expectedRosterDigest': roster_preview['digest']})
            assert published_exam['state'] == 'PUBLISHED' and published_exam['candidateCount'] == 1
            attempt_url = exam_url + '/attempt'
            for _ in range(80):
                try:
                    started_attempt = request(attempt_url + '/start', 'org-admin', admin_password, {})['attempt']
                    break
                except urllib.error.HTTPError as error:
                    if error.code != 409:
                        raise
                    time.sleep(.1)
            else:
                raise RuntimeError('Exam did not open within the expected window')
            student_paper = request(attempt_url + '/paper', 'org-admin', admin_password)
            assert student_paper['snapshotId'] == saved_snapshot['id']
            assert 'solution' not in json.dumps(student_paper) and 'analysis' not in json.dumps(student_paper)
            if args.concurrency:
                competing_answers = [
                    {'single:1': {'optionId': 'b'}, 'single:2': {'optionId': choice}}
                    for choice in ['a', 'b']
                ]

                def save_answers(answers):
                    return request(attempt_url + '/answers', 'org-admin', admin_password,
                                   {'revision': 0, 'answers': answers}, method='PUT')

                replies = simultaneous_requests([lambda: save_answers(competing_answers[0]),
                                                 lambda: save_answers(competing_answers[1])])
                assert sorted(status for status, _ in replies) == [200, 409], replies
                winner = next(index for index, (status, _) in enumerate(replies) if status == 200)
                saved_attempt = replies[winner][1]
                current = request(attempt_url, 'org-admin', admin_password)['attempt']
                assert current == saved_attempt['attempt']
                assert current['answers']['single:2']['optionId'] == competing_answers[winner]['single:2']['optionId']
                print('PASS: concurrent writes at the same revision persist only the winning answer', flush=True)
            else:
                saved_attempt = request(attempt_url + '/answers', 'org-admin', admin_password,
                                        {'revision': 0, 'answers': {'single:1': {'optionId': 'b'}}}, method='PUT')
            assert saved_attempt['accepted'] is True and saved_attempt['attempt']['revision'] == 1

            original = request('/organizations/' + org['id'], 'org-admin', admin_password)
            process.close()
            process = None
            process = start(log)
            restored = request('/organizations/' + org['id'], 'org-admin', admin_password)
            assert restored == original, 'Persistent organization changed after restart'
            permissions = request('/organizations/' + org['id'] + '/permissions?node=' + org['rootNodeId'],
                                  'org-admin', admin_password)
            assert permissions['LEVEL_MANAGE'] is True
            local_permissions = request('/organizations/' + org['id'] + '/permissions?node=' + node,
                                        'org-admin', admin_password)
            assert local_permissions['EXAM_ORGANIZE'] is True
            roster = request('/organizations/' + org['id'] + '/roles/' + inherited_role + '/members',
                             'org-admin', admin_password)
            assert roster[0]['inherited'] is True and roster[0]['explicit'] is False

            restored_space = request('/organizations/' + org['id'] + '/spaces/' + space,
                                     'org-admin', admin_password)
            assert restored_space['space']['revision'] == 1
            assert restored_space['space']['publicRead'] is True
            public_path = '/public/organizations/' + org['id'] + '/spaces/' + space
            assert request(public_path + '/directories', 'org-admin', admin_password)[0]['name'] == 'Persistent directory'
            public_question = public_path + '/questions/refs/' + completed['refId']
            published = request(public_question, 'org-admin', admin_password)
            assert published['content']['title'] == 'Persistent question'
            assert 'solution' not in published['content']
            assert 'private explanation' not in json.dumps(published)
            auth = base64.b64encode(f'org-admin:{admin_password}'.encode()).decode()
            attachment_url = url + public_question + '/versions/' + completed['versionId'] + '/attachments/' + attachment['id']
            with urllib.request.urlopen(urllib.request.Request(attachment_url, headers={'Authorization': 'Basic ' + auth}), timeout=5) as response:
                assert response.read() == png
            maintenance = request('/organizations/' + org['id'] + '/spaces/' + space + '/questions/refs/' + completed['refId'] + '/maintenance',
                                  'org-admin', admin_password)
            assert maintenance['content']['solution']['optionId'] == 'a'
            restored_paper = request(paper_url, 'org-admin', admin_password)
            assert restored_paper['state'] == 'COMPLETED'
            assert restored_paper['revision'] == 4 and restored_paper['maxScore'] == 5.0
            assert restored_paper['latestSnapshotId'] == saved_snapshot['id']
            for position, selection in filled['selections'].items():
                restored_selection = dict(restored_paper['selections'][position])
                assert restored_selection.pop('contentSnapshotId') == saved_snapshot['id']
                original_selection = dict(selection)
                original_selection.pop('contentSnapshotId', None)
                assert restored_selection == original_selection
            restored_snapshot = request(paper_url + '/snapshots/' + saved_snapshot['id'], 'org-admin', admin_password)
            assert restored_snapshot == saved_snapshot
            reference_answer = request(paper_url + '/items/single:1/reference-answer', 'org-admin', admin_password)
            assert reference_answer['solution']['optionId'] == 'a'
            file_request = urllib.request.Request(url + paper_url + '/items/single:1/attachments/' + attachment['id'],
                           headers={'Authorization': 'Basic ' + base64.b64encode(f'org-admin:{admin_password}'.encode()).decode()})
            with urllib.request.urlopen(file_request, timeout=5) as response:
                assert response.read() == png
            organized = request(exam_base + '?contextId=' + node, 'org-admin', admin_password)
            assert [activity['id'] for activity in organized['items']] == [exam['id']]
            takeovers = request(exam_base + '/contexts/' + node + '/takeovers', 'org-admin', admin_password)
            assert takeovers['items'] == []
            restored_exam = request(exam_url, 'org-admin', admin_password)
            assert {k: v for k, v in restored_exam.items() if k != 'phase'} == {k: v for k, v in published_exam.items() if k != 'phase'}
            recovered_attempt = request(attempt_url, 'org-admin', admin_password)['attempt']
            assert recovered_attempt == saved_attempt['attempt']
            assert recovered_attempt['id'] == started_attempt['id']
            frozen_roster = request(exam_url + '/candidates', 'org-admin', admin_password)['items']
            assert len(frozen_roster) == 1 and frozen_roster[0]['memberId'] == original['members'][0]['id']
            assert request(exam_url + '/paper', 'org-admin', admin_password)['id'] == saved_snapshot['id']
            assert request(exam_url + '/paper/items/single:1/reference-answer', 'org-admin', admin_password)['solution']['optionId'] == 'a'
            assert request(exam_url + '/my-entry', 'org-admin', admin_password)['candidateId'] == frozen_roster[0]['id']
            request('/organizations/' + org['id'] + '/nodes/' + node + '/members/' + original['members'][0]['id'],
                    'org-admin', admin_password, {'actorRole': role, 'assigned': False}, method='PUT')
            # Losing the live classification does not remove the already-frozen personal entry.
            assert request(exam_url + '/my-entry', 'org-admin', admin_password)['candidateId'] == frozen_roster[0]['id']
            submission = {'revision': recovered_attempt['revision'],
                          'answers': {'single:2': None} if args.concurrency else {}}

            def submit():
                return request(attempt_url + '/submit', 'org-admin', admin_password, submission)

            if args.concurrency:
                replies = simultaneous_requests([submit] * 8)
                assert all(status == 200 for status, _ in replies), replies
                submitted = replies[0][1]
                assert all(reply['accepted'] and reply['attempt'] == submitted['attempt']
                           for _, reply in replies), replies
            else:
                submitted = submit()
                assert submit()['attempt'] == submitted['attempt']
            assert submitted['accepted'] is True and submitted['attempt']['state'] == 'SUBMITTED'
            assert submitted['attempt']['answers']['single:1']['optionId'] == 'b'
            request('/organizations/' + org['id'] + '/nodes/' + node + '/members/' + original['members'][0]['id'],
                    'org-admin', admin_password, {'actorRole': role, 'assigned': True}, method='PUT')
            for _ in range(60):
                results = request(exam_url + '/results', 'org-admin', admin_password)['items']
                if results:
                    break
                time.sleep(.15)
            assert len(results) == 1, results
            result = results[0]
            if args.concurrency:
                assert result['candidateId'] == frozen_roster[0]['id'], result
                print('PASS: eight concurrent submissions return one answer state and one result', flush=True)
            assert result['gradingState'] == 'FINAL' and result['totalScore'] == 0
            assert all(i['sourceSpaceId'] == space and i['sourceRefId'] for i in result['items'])
            grader_account = request('/platform/accounts', 'platform', password,
                                     {'login': 'smoke-grader', 'password': admin_password})['id']
            grader_member = request('/organizations/' + org['id'] + '/members', 'org-admin', admin_password,
                                    {'actorRole': role, 'accountId': grader_account, 'name': 'Smoke grader'})['id']
            grader_role = request('/organizations/' + org['id'] + '/roles', 'org-admin', admin_password,
                                  {'actorRole': role, 'nodeId': node, 'name': 'Grader'})['id']
            request('/organizations/' + org['id'] + '/roles/' + grader_role + '/capabilities/GRADE',
                    'org-admin', admin_password, {'actorRole': role, 'allowed': True}, method='PUT')
            request('/organizations/' + org['id'] + '/roles/' + grader_role + '/members/' + grader_member,
                    'org-admin', admin_password, {'actorRole': role, 'assigned': True}, method='PUT')
            candidates = request(exam_url + '/grading-candidates', 'org-admin', admin_password,
                                 {'selectors': [{'nodeId': node, 'roleId': grader_role}], 'resultId': result['id']})
            assert candidates[0]['memberId'] == grader_member
            task = request(exam_url + '/grading-assignments', 'org-admin', admin_password,
                           {'assignments': [{'resultId': result['id'], 'resultRevision': 0, 'assignmentRevision': 0,
                                             'graderMemberId': grader_member, 'kind': 'CORRECTION', 'reason': 'Review scoring'}]})[0]
            grader_login = 'smoke-grader'
            if args.concurrency:
                alternate_login = 'smoke-grader-alternate'
                alternate_account = request('/platform/accounts', 'platform', password,
                                            {'login': alternate_login, 'password': admin_password})['id']
                alternate_member = request('/organizations/' + org['id'] + '/members', 'org-admin', admin_password,
                                           {'actorRole': role, 'accountId': alternate_account, 'name': 'Alternate grader'})['id']
                request('/organizations/' + org['id'] + '/roles/' + grader_role + '/members/' + alternate_member,
                        'org-admin', admin_password, {'actorRole': role, 'assigned': True}, method='PUT')

                def reassign(member, reason):
                    return request(exam_url + '/grading-assignments', 'org-admin', admin_password,
                                   {'assignments': [{'resultId': result['id'], 'resultRevision': result['revision'],
                                      'assignmentRevision': task['assignmentRevision'], 'graderMemberId': member,
                                      'kind': 'CORRECTION', 'reason': reason}]})[0]

                replies = simultaneous_requests([lambda: reassign(grader_member, 'Retain reviewer'),
                                                 lambda: reassign(alternate_member, 'Change reviewer')])
                assert sorted(status for status, _ in replies) == [200, 409], replies
                winning_task = next(reply for status, reply in replies if status == 200)
                tasks = request(exam_url + '/grading-assignments', 'org-admin', admin_password)['items']
                assert {item['id']: item['state'] for item in tasks} == {task['id']: 'REPLACED',
                                                                        winning_task['id']: 'ACTIVE'}, tasks
                current_result = request(exam_url + '/results/' + result['id'], 'org-admin', admin_password)
                assert current_result['activeTaskId'] == winning_task['id'], current_result
                assert current_result['assignmentRevision'] == task['assignmentRevision'] + 1
                old_task_path = '/organizations/' + org['id'] + '/grading/tasks/' + task['id'] + '/complete'
                try:
                    request(old_task_path, grader_login, admin_password,
                            {'assignmentRevision': task['assignmentRevision'], 'resultRevision': result['revision'],
                             'scores': [], 'reason': 'Stale task'})
                except urllib.error.HTTPError as error:
                    assert error.code == 409
                else:
                    raise AssertionError('Replaced grading task still accepts writes')
                task = winning_task
                if task['graderMemberId'] == alternate_member:
                    grader_login = alternate_login
                print('PASS: concurrent reassignment leaves one active task and rejects old task writes', flush=True)
            task_url = '/organizations/' + org['id'] + '/grading/tasks/' + task['id']
            grant_url = f"/organizations/{org['id']}/roles/{grader_role}/capabilities/GRADE"
            permission_url = f"/organizations/{org['id']}/permissions?node={node}"
            request(grant_url, 'org-admin', admin_password,
                    {'contextNodeId': org['rootNodeId'], 'allowed': False}, method='PUT')
            assert request(permission_url, grader_login, admin_password)['GRADE'] is False
            try:
                request(task_url, grader_login, admin_password)
            except urllib.error.HTTPError as denied:
                assert denied.code == 403
            else:
                raise AssertionError('Revoked grader could still read assigned work')
            request(grant_url, 'org-admin', admin_password,
                    {'contextNodeId': org['rootNodeId'], 'allowed': True}, method='PUT')
            assert request(permission_url, grader_login, admin_password)['GRADE'] is True
            work = request(task_url, grader_login, admin_password)
            assert work['references']['single:1']['solution']['optionId'] == 'a'
            completion = {'assignmentRevision': task['assignmentRevision'], 'resultRevision': result['revision'],
                          'scores': [{'position': 'single:1', 'leafKey': 'item', 'earnedScore': '1.00', 'comment': 'Reviewed'}],
                          'reason': 'Confirmed score correction'}
            record = request(task_url + '/complete', grader_login, admin_password, completion)
            assert request(task_url + '/complete', grader_login, admin_password, completion) == record
            record_url = '/organizations/' + org['id'] + '/grading/records/' + record['id'] + '/result'
            corrected = request(record_url, grader_login, admin_password)
            assert corrected['id'] == result['id'] and corrected['totalScore'] == 1 and corrected['corrected'] is True
            assert all(i['sourceSpaceId'] == space and i['sourceRefId'] for i in corrected['items'])
            process.close()
            process = None
            process = start(log)
            assert request(record_url, grader_login, admin_password) == corrected
            assert request(exam_url + '/results/' + result['id'], 'org-admin', admin_password) == corrected
            org_path = '/organizations/' + org['id']
            revision = request(org_path, 'org-admin', admin_password)['policyRevision']
            applied = request(org_path + '/configuration-templates', 'org-admin', admin_password,
                              {'contextNodeId': org['rootNodeId'], 'templateId': 'training', 'includeSpaces': True,
                               'branchName': 'Smoke training', 'revision': revision}, request_key='training-config')
            assert applied == {'nodes': 2, 'roles': 6, 'spaces': 3}
            created_spaces = request(org_path + '/spaces?limit=100', 'org-admin', admin_password)['items']
            assert sum(s['space']['name'].startswith('Smoke training · ') and not s['space']['publicRead']
                       for s in created_spaces) == 3
            if args.load_users:
                exercise_concentrated_exam(request, org, node, saved_snapshot['id'],
                                           password, admin_password, args.load_users)
            print('PASS: HTTP publication/attempt persistence, automatic grading, scoped grader selection, correction, immutable completion receipt, result/record persistence after restart, and training template')
        except Exception:
            log.flush()
            log.seek(0)
            print(log.read())
            raise
        finally:
            if process is not None:
                process.close()
