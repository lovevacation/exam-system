#!/usr/bin/env python3
"""Verify Redis login through the four services and the Caddy session profile."""
import base64
import json
import os
from pathlib import Path
import secrets
import subprocess
import tempfile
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


def main():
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
                call('GET', '/public' + org + '/spaces')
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
                call('POST', '/auth/logout-all', latest, status=204)
                call('GET', '/auth/session', latest, status=401)
                call('GET', '/auth/session', parallel, status=401)
                print('PASS: Bearer and browser sessions, CSRF, organization restore, gateway routing and revocation')
        except Exception:
            print(logfile.read_text())
            raise


if __name__ == '__main__':
    main()
