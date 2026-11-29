#!/usr/bin/env python3
"""Verify Redis login through the four services and the Caddy session profile."""
from datetime import datetime, timedelta, timezone
import argparse
import base64
import json
import os
from pathlib import Path
import secrets
import subprocess
import tempfile
import time
import urllib.error
import urllib.request
from contextlib import ExitStack
from http.cookies import SimpleCookie

from smoke_services import free_port, start_services

ROOT = Path(__file__).resolve().parents[1]


def key(*args, input_data=None):
    return subprocess.check_output(['openssl', *args], input=input_data)


def request(base, method, path, token=None, payload=None, status=200, extra=None, response_headers=False):
    headers = {'Content-Type': 'application/json', **(extra or {})}
    if token:
        headers['Authorization'] = 'Bearer ' + token
    data = payload if isinstance(payload, bytes) else None if payload is None else json.dumps(payload).encode()
    req = urllib.request.Request(base + path, method=method, data=data, headers=headers)
    try:
        with urllib.request.urlopen(req, timeout=10) as res:
            assert res.status == status, (path, res.status, status)
            body = res.read()
            value = json.loads(body) if body and res.headers.get_content_type() == 'application/json' else body or None
            return (value, res.headers) if response_headers else value
    except urllib.error.HTTPError as error:
        assert error.code == status, (path, error.code, error.read().decode())
        return None


def verify_grading_delegation(call, password):
    def login(name):
        return call('POST', '/auth/login', payload={'login': name, 'password': password})

    root_session = login('platform')
    root_token = root_session['accessToken']
    org = call('POST', '/platform/organizations', root_token,
               {'name': '阅卷授权验收机构', 'accountId': root_session['accountId']})
    base = '/organizations/' + org['id']
    root = org['rootNodeId']
    call('PUT', '/auth/organization', root_token, {'orgId': org['id']})

    def node(name):
        return call('POST', base + '/nodes', root_token, {
            'contextNodeId': root, 'parentId': root, 'name': name,
        })['id']

    def role(node_id, name):
        return call('POST', base + '/roles', root_token, {
            'contextNodeId': root, 'nodeId': node_id, 'name': name,
        })['id']

    def grant(token, scope, role_id, code, status=200):
        call('PUT', base + f'/roles/{role_id}/capabilities/{code}', token,
             {'contextNodeId': scope, 'allowed': True}, status=status)

    def appoint(token, scope, role_id, member, status=200):
        call('PUT', base + f'/roles/{role_id}/members/{member}', token,
             {'contextNodeId': scope, 'assigned': True}, status=status)

    def member(login_name, name):
        account = call('POST', '/platform/accounts', root_token,
                       {'login': login_name, 'password': password})
        person = call('POST', base + '/members', root_token,
                      {'contextNodeId': root, 'accountId': account['id'], 'name': name})
        token = login(login_name)['accessToken']
        call('PUT', '/auth/organization', token, {'orgId': org['id']})
        return person['id'], token

    def allowed(token, scope, capability):
        return call('GET', base + '/permissions?node=' + scope, token)[capability]

    class_a, class_b = node('一班'), node('二班')
    manager = role(class_a, '一班管理员')
    grader = role(class_a, '独立阅卷身份')
    new_grader = role(class_a, '一班待授权身份')
    outside = role(class_b, '二班待授权身份')
    manager_member, manager_token = member('class-manager', '班级管理员')
    candidate, candidate_token = member('grader-candidate', '待任命阅卷人')
    observer, observer_token = member('grant-observer', '待授权身份持有人')
    grant(root_token, root, manager, 'LEVEL_MANAGE')
    grant(root_token, root, grader, 'GRADE')
    appoint(root_token, root, manager, manager_member)
    appoint(root_token, root, new_grader, observer)
    appoint(root_token, root, outside, observer)

    # Follow the same read paths used by the app to check durable state after denial.
    def assert_unchanged(before):
        after = call('GET', base, root_token)
        assert after['policyRevision'] == before['policyRevision'], '拒绝后策略修订发生变化'

        def assignments(view):
            return {(row['memberId'], row['roleId']) for row in view['assignments']}

        assert assignments(after) == assignments(before), '拒绝后任命记录发生变化'

    def assert_denied(scope, target_role, existing_grader):
        before = call('GET', base, root_token)
        grant(manager_token, scope, target_role, 'GRADE', status=403)
        appoint(manager_token, scope, existing_grader, candidate, status=403)
        assert_unchanged(before)
        assert not allowed(observer_token, scope, 'GRADE'), '拒绝后目标身份仍被授予了阅卷权'
        assert not allowed(candidate_token, scope, 'GRADE'), '拒绝后候选人获得了阅卷权'

    assert_denied(class_a, new_grader, grader)
    print('PASS: 仅有层级管理权时，授予阅卷权与任命阅卷人均被拒绝。')

    appoint(root_token, root, grader, manager_member)
    assert allowed(manager_token, class_a, 'GRADE'), '独立阅卷身份应允许本人阅卷'
    assert_denied(class_a, new_grader, grader)
    print('PASS: 同账号的独立阅卷身份可供本人使用，不能用于管理身份授权。')

    grant(root_token, root, manager, 'GRADE')
    # The same login session picks up the updated role, without issuing a fresh token.
    grant(manager_token, class_a, new_grader, 'GRADE')
    appoint(manager_token, class_a, new_grader, candidate)
    assert allowed(observer_token, class_a, 'GRADE'), '目标身份的授权未生效'
    assert allowed(candidate_token, class_a, 'GRADE'), '合法任命未生效'
    print('PASS: 管理身份获授阅卷权后，班级管理员可配置并任命本班阅卷人。')

    before = call('GET', base, root_token)
    grant(manager_token, class_a, outside, 'GRADE', status=403)
    grant(manager_token, class_b, outside, 'GRADE', status=403)
    assert_unchanged(before)
    assert not allowed(observer_token, class_b, 'GRADE'), '越权拒绝后二班身份被授予了阅卷权'
    assert not allowed(candidate_token, class_b, 'GRADE'), '本班阅卷权越过了同级班级'
    print('PASS: 跨班授权被拒绝，策略修订与任命记录保持一致。')


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--grading-delegation-only', action='store_true',
                        help='Run only grading delegation through real HTTP and Redis sessions')
    args = parser.parse_args()
    secret = secrets.token_hex(16)
    private = key('genpkey', '-algorithm', 'ED25519', '-outform', 'DER')
    public = key('pkey', '-inform', 'DER', '-pubout', '-outform', 'DER', input_data=private)
    with tempfile.TemporaryDirectory(prefix='exam-auth-') as directory, ExitStack() as cleanup:
        port = str(free_port())
        env = {
            **os.environ,
            'PORT': port,
            'EXAM_PLATFORM_LOGIN': 'platform',
            'EXAM_PLATFORM_PASSWORD': secret,
            'EXAM_DB_URL': 'jdbc:h2:file:' + directory + '/db',
            'EXAM_DB_USER': 'sa',
            'EXAM_DB_PASSWORD': '',
            'EXAM_SMOKE_SESSION': 'true',
            'EXAM_AUTH_REDIS_PREFIX': 'exam:smoke:' + secrets.token_hex(12) + ':',
            'EXAM_AUTH_COOKIE_SECURE': 'true',
            'EXAM_AUTH_PRIVATE_KEY': base64.b64encode(private).decode(),
            'EXAM_AUTH_PUBLIC_KEY': base64.b64encode(public).decode(),
        }
        logfile = Path(directory) / 'server.log'
        try:
            with logfile.open('w') as log:
                endpoints = start_services(ROOT, directory, env, log, cleanup)
                base = 'http://127.0.0.1:' + port + '/api'

                def call(method, path, token=None, payload=None, status=200, extra=None, response_headers=False):
                    return request(base, method, path, token, payload, status, extra, response_headers)

                if args.grading_delegation_only:
                    verify_grading_delegation(call, secret)
                    return

                browser_login = '/auth/browser-login'
                browser_session = '/auth/browser-session'
                browser_write = {'X-Exam-Browser': '1', 'Sec-Fetch-Site': 'same-origin'}

                def browser_sign_in(username):
                    result, headers = call('POST', browser_login, payload={'login': username, 'password': secret},
                                           status=204, extra=browser_write, response_headers=True)
                    assert result is None
                    parsed = SimpleCookie(headers['Set-Cookie'])['__Host-exam-session']
                    assert parsed['secure'] and parsed['httponly'] and parsed['samesite'] == 'Lax'
                    assert parsed['path'] == '/' and not parsed['domain'] and int(parsed['max-age']) > 0
                    return {'Cookie': '__Host-exam-session=' + parsed.value}

                path = '/auth/login'
                call('POST', path, payload={'login': 'platform', 'password': 'incorrect'}, status=401)
                ticket = call('POST', path, payload={'login': 'platform', 'password': secret})
                admin = ticket['accessToken']
                assert call('GET', '/me/platform-access', admin)['platformAdmin']
                call('POST', browser_login, payload={'login': 'platform', 'password': secret}, status=403)
                call('POST', browser_login, payload={'login': 'platform', 'password': secret}, status=403,
                     extra={**browser_write, 'Sec-Fetch-Site': 'same-site'})
                browser_admin = browser_sign_in('platform')
                restored = call('GET', browser_session, extra=browser_admin)
                assert restored['platformAdmin'] and restored['organization'] is None
                assert 'accessToken' not in restored
                assert call('GET', '/me/organizations', admin) == []
                public = '/public/platform/resources'
                manage = '/platform/resources'
                assert call('GET', public) == []
                call('GET', manage, status=401)
                boundary = secrets.token_hex(16)
                body = (
                    f'--{boundary}\r\nContent-Disposition: form-data; name="metadata"\r\n'
                    'Content-Type: application/json\r\n\r\n{"title":"Guide","description":"Exam instructions"}\r\n'
                    f'--{boundary}\r\nContent-Disposition: form-data; name="file"; filename="guide.txt"\r\n'
                    f'Content-Type: text/plain\r\n\r\nexam guide\r\n--{boundary}--\r\n'
                ).encode()
                draft = call('POST', manage, admin, body,
                             extra={'Content-Type': 'multipart/form-data; boundary=' + boundary})
                detail = public + '/' + draft['id']
                visibility = manage + '/' + draft['id'] + '/visibility'
                call('GET', detail, status=404)
                call('GET', detail + '/attachment', status=404)
                call('PUT', visibility, admin, {'published': True}, status=204)
                assert call('GET', public)[0]['id'] == draft['id']
                assert call('GET', detail)['title'] == 'Guide'
                assert call('GET', detail + '/attachment') == b'exam guide'
                call('PUT', visibility, admin, {'published': False}, status=204)
                call('GET', detail + '/attachment', status=404)
                first = call('POST', '/platform/organizations', admin,
                             {'name': 'First', 'accountId': ticket['accountId']})
                one = first['id']
                call('PUT', '/auth/organization', payload={'orgId': one}, status=403, extra=browser_admin)
                call('PUT', '/auth/organization', payload={'orgId': one}, extra={**browser_admin, **browser_write})
                assert call('GET', browser_session, extra=browser_admin)['organization']['id'] == one
                call('GET', '/organizations/' + one + '/exams/mine', extra=browser_admin)
                call('POST', '/platform/accounts', payload={'login': 'denied', 'password': secret},
                     status=403, extra=browser_admin)
                call('POST', '/platform/accounts', payload={'login': 'denied', 'password': secret},
                     status=403, extra={**browser_admin, **browser_write, 'Sec-Fetch-Site': 'cross-site'})
                call('POST', '/platform/accounts', payload={'login': 'cookie-created', 'password': secret},
                     extra={**browser_admin, **browser_write})
                two = call('POST', '/platform/organizations', admin,
                           {'name': 'Second', 'accountId': ticket['accountId']})['id']
                assert len(call('GET', '/me/organizations?limit=2', admin)) == 2
                org = '/organizations/' + one
                call('GET', org, admin, status=403)
                assert call('PUT', '/auth/organization', admin, {'orgId': one})['memberId']
                call('GET', org, admin, extra={'X-Exam-Identity': 'ignored-client-value'})
                assert call('GET', org + '/management-nodes', admin)[0]['id'] == first['rootNodeId']
                call('GET', '/organizations/' + two, admin, status=403)
                call('GET', org, status=401, extra={'X-Exam-Identity': 'invalid'})
                request(endpoints['ORG'], 'GET', org, admin, status=401)
                call('GET', org + '/spaces?limit=2', admin)
                call('GET', org + '/question-drafts?limit=2', admin)
                template_path = org + '/configuration-templates'
                scope = first['rootNodeId']
                assert any(row['plan']['id'] == 'training' and row['allowed']
                           for row in call('GET', template_path + '?contextNodeId=' + scope, admin))
                call('GET', template_path + '?contextNodeId=' + scope, status=401)
                revision = call('GET', org, admin)['policyRevision']
                applied = call('POST', template_path, admin,
                               {'contextNodeId': scope, 'templateId': 'training', 'revision': revision},
                               extra={'Idempotency-Key': 'training-smoke'})
                assert applied == {'nodes': 2, 'roles': 6, 'spaces': 0}
                question_space = call('POST', org + '/spaces', admin,
                                      {'contextNodeId': first['rootNodeId'], 'name': 'Question editor'})['id']
                question_draft = call('POST', org + '/question-drafts', admin,
                                      {'targetSpaceId': question_space, 'type': 'TEXT'},
                                      extra={'Idempotency-Key': 'question-editor-smoke'})
                draft_attachments = org + '/question-drafts/' + question_draft['id'] + '/attachments'
                assert call('GET', draft_attachments, admin) == []
                call('GET', draft_attachments, status=401)
                paper = call('POST', org + '/papers', admin, {'title': 'Paper workspace'},
                             extra={'Idempotency-Key': 'paper-workspace-smoke'})
                transfer_candidates = org + '/papers/' + paper['id'] + '/transfer-candidates'
                assert call('GET', transfer_candidates, admin)['items'] == []
                call('GET', transfer_candidates, status=401)
                call('GET', org + '/exams/mine?limit=2', admin)
                call('GET', '/public' + org + '/spaces', status=401)
                student = call('POST', '/platform/accounts', admin,
                               {'login': 'student', 'password': secret})
                lookup = '/platform/accounts?login=student'
                assert call('GET', lookup, admin) == {'id': student['id'], 'login': 'student'}
                bound = call('POST', org + '/members/by-login', admin,
                             {'contextNodeId': first['rootNodeId'], 'login': 'student',
                              'name': 'Student'})
                student_ticket = call('POST', path, payload={'login': 'student', 'password': secret})
                user = student_ticket['accessToken']
                call('GET', lookup, user, status=403)
                entitlements = '/me/platform-entitlements'
                assert call('GET', entitlements, user)['tier'] == 'USER'
                public_org = '/public' + org + '/spaces/' + question_space
                call('GET', public_org, user, status=404)
                call('PUT', org + '/spaces/' + question_space, admin, {
                    'revision': 0, 'name': 'Question editor', 'description': 'External material',
                    'status': 'ACTIVE', 'publicRead': True,
                })
                call('GET', '/public/organizations', status=401)
                assert one in [row['id'] for row in call('GET', '/public/organizations', user)['items']]
                public_browser_student = browser_sign_in('student')
                assert call('GET', public_org, extra=public_browser_student)['effectiveLevel'] == 1
                assert call('GET', public_org + '/directories', user) == []
                assert call('GET', public_org + '/references', user) == []
                assert call('GET', public_org + '/questions', user)['items'] == []
                call('GET', public_org + '/questions', status=401)
                call('GET', org + '/ai-access', user, status=403)
                vip_path = '/platform/accounts/' + student['id'] + '/vip'
                now = datetime.now(timezone.utc).replace(tzinfo=None, microsecond=0)
                vip_input = {'revision': 0, 'startsAt': (now - timedelta(minutes=1)).isoformat(),
                             'expiresAt': (now + timedelta(hours=1)).isoformat()}
                call('PUT', vip_path, user, vip_input, status=403)
                assert call('PUT', vip_path, admin, vip_input)['status'] == 'ACTIVE'
                assert call('GET', entitlements, extra=public_browser_student)['platformAi']
                assert call('DELETE', vip_path + '?revision=1', admin)['status'] == 'REVOKED'
                assert not call('GET', entitlements, user)['platformAi']

                call('PUT', '/auth/organization', user, {'orgId': one})
                call('GET', org, user)
                assert call('GET', org + '/management-nodes', user) == []
                assert not call('GET', '/me/platform-access', user)['platformAdmin']
                call('GET', manage, user, status=403)
                call('DELETE', '/auth/organization', user, status=204)
                assert call('GET', '/auth/session', user)['orgId'] is None
                call('GET', org, user, status=403)
                assert call('GET', '/me/organizations', user)[0]['id'] == one
                call('PUT', '/auth/organization', user, {'orgId': one})
                browser_student = browser_sign_in('student')
                call('PUT', '/auth/organization', payload={'orgId': one},
                     extra={**browser_student, **browser_write})
                assert call('GET', browser_session, extra=browser_student)['organization']['id'] == one
                revision = call('GET', org, admin)['policyRevision']
                call('PUT', org + '/members/' + bound['id'] + '/state', admin,
                     {'contextNodeId': first['rootNodeId'], 'action': 'UNBIND', 'revision': revision})
                call('GET', org, user, status=403)
                assert call('GET', browser_session, extra=browser_student)['organization'] is None
                call('GET', org, extra=browser_student, status=403)
                call('GET', '/me/platform-access', extra=browser_student)
                assert call('GET', '/me/organizations', user) == []
                previous = '/me/previous-bindings'
                assert call('GET', previous, admin) == []
                old_binding = call('GET', previous, extra=browser_student)
                assert old_binding == [{'orgId': one, 'organizationName': 'First',
                                        'memberId': bound['id'], 'memberName': 'Student'}]
                reclaim = previous + '/' + one + '/' + bound['id']
                call('POST', reclaim, admin, status=403)
                call('POST', reclaim, extra=browser_student, status=403)
                call('POST', reclaim, extra={**browser_student, **browser_write}, status=204)
                assert call('GET', previous, extra=browser_student) == []
                assert call('GET', '/me/organizations', user) == []
                revision = call('GET', org, admin)['policyRevision']
                call('PUT', org + '/members/' + bound['id'] + '/state', admin,
                     {'contextNodeId': first['rootNodeId'], 'action': 'ENABLE', 'revision': revision})
                assert call('GET', '/me/organizations', user)[0]['id'] == one
                call('POST', '/auth/logout', extra=browser_admin, status=403)
                _, signout_headers = call('POST', '/auth/logout', extra={**browser_admin, **browser_write},
                                          status=204, response_headers=True)
                clearing = SimpleCookie(signout_headers['Set-Cookie'])['__Host-exam-session']
                assert clearing['max-age'] == '0' and not clearing.value
                call('GET', browser_session, extra=browser_admin, status=401)
                call('GET', public, extra=browser_admin)
                another = call('POST', path, payload={'login': 'platform', 'password': secret})['accessToken']
                call('POST', '/auth/logout', admin, status=204)
                call('POST', '/auth/logout', admin, status=204)
                call('GET', '/auth/session', admin, status=401)
                call('GET', '/auth/session', another)
                old = call('POST', path, payload={'login': 'platform', 'password': secret})['accessToken']
                new_password = secrets.token_hex(16)
                call('PUT', '/auth/password', another,
                     {'currentPassword': secret, 'newPassword': new_password}, status=204)
                call('GET', '/auth/session', old, status=401)
                call('GET', browser_session, extra=browser_student)
                call('POST', path, payload={'login': 'platform', 'password': secret}, status=401)
                latest = call('POST', path, payload={'login': 'platform', 'password': new_password})['accessToken']
                parallel = call('POST', path, payload={'login': 'platform', 'password': new_password})['accessToken']
                call('PUT', '/auth/organization', latest, {'orgId': one})
                admitted = org + '/exams/mine'
                started = time.time_ns() // 1_000_000
                _, headers = request(
                    endpoints['ORG'].removesuffix('/api'), 'GET', '/internal/auth/verify',
                    latest, status=204, response_headers=True, extra={
                        'X-Exam-Audience': 'exam',
                        'X-Forwarded-Method': 'GET',
                        'X-Forwarded-Uri': '/api' + admitted,
                    })
                proof = headers['X-Exam-Identity']
                data = proof.split('.')[0]
                expiry = json.loads(base64.urlsafe_b64decode(data + '=' * (-len(data) % 4)))['expiresAtMs']
                assert started + 30_000 <= expiry <= time.time_ns() // 1_000_000 + 30_000
                call('POST', '/auth/logout-all', latest, status=204)
                call('GET', '/auth/session', latest, status=401)
                call('GET', '/auth/session', parallel, status=401)
                call('GET', admitted, latest, status=401)
                request(endpoints['EXAM'], 'GET', admitted, extra={'X-Exam-Identity': proof})
                print('PASS: Bearer and browser sessions, CSRF, organization restore, gateway routing and revocation')
        except Exception:
            print(logfile.read_text())
            raise


if __name__ == '__main__':
    main()
