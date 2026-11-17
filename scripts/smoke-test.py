#!/usr/bin/env python3
"""Run the packaged server twice against one temporary file database.
Usage: JAVA=/path/to/java python3 scripts/smoke-test.py
No existing database or fixed bootstrap credentials are used.
"""
import base64
import json
import os
from pathlib import Path
import secrets
import socket
import subprocess
import tempfile
import time
import urllib.request
import urllib.error

ROOT = Path(__file__).resolve().parents[1]
JAR = ROOT / 'es-manage/target/es-manage-0.0.1-SNAPSHOT.jar'
assert JAR.exists(), 'Run ./mvnw package first'

with tempfile.TemporaryDirectory(prefix='exam-smoke-') as temporary:
    with socket.socket() as sock:
        sock.bind(('127.0.0.1', 0))
        port = sock.getsockname()[1]
    password = secrets.token_urlsafe(24)
    admin_password = secrets.token_urlsafe(24)
    env = dict(os.environ, PORT=str(port), EXAM_PLATFORM_LOGIN='platform',
               EXAM_PLATFORM_PASSWORD=password, EXAM_DB_URL='jdbc:h2:file:' + temporary + '/db',
               EXAM_DB_USER='sa', EXAM_DB_PASSWORD='')
    url = f'http://127.0.0.1:{port}/api'

    def request(path, user, secret, body=None, method=None):
        token = base64.b64encode(f'{user}:{secret}'.encode()).decode()
        req = urllib.request.Request(url + path, headers={'Authorization': 'Basic ' + token,
                                     'Content-Type': 'application/json'},
                                     data=None if body is None else json.dumps(body).encode(), method=method)
        with urllib.request.urlopen(req, timeout=5) as response:
            value = response.read()
            return json.loads(value) if value else None

    def start(log):
        process = subprocess.Popen([os.environ.get('JAVA', 'java'), '-jar', str(JAR)],
                                   cwd=temporary, env=env, stdout=log, stderr=log)
        for _ in range(120):
            if process.poll() is not None:
                raise RuntimeError('Server exited; inspect smoke log')
            try:
                with socket.create_connection(('127.0.0.1', port), timeout=.2):
                    # A successful authenticated request also waits for bootstrap completion.
                    request('/platform/accounts', 'platform', password,
                            {'login': 'readiness-' + secrets.token_hex(4), 'password': admin_password})
                    return process
            except (OSError, urllib.error.URLError):
                time.sleep(.25)
        process.terminate()
        process.wait(timeout=15)
        raise RuntimeError('Server startup timed out')

    def stop(process):
        process.terminate()
        process.wait(timeout=20)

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
            original = request('/organizations/' + org['id'], 'org-admin', admin_password)
            stop(process)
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
            public_url = url + '/public/organizations/' + org['id'] + '/spaces/' + space + '/directories'
            with urllib.request.urlopen(public_url, timeout=5) as response:
                assert json.load(response)[0]['name'] == 'Persistent directory'

            print('PASS: packaged HTTP server, authentication, organization and space creation, anonymous public access, inherited membership, database restart persistence')
        except Exception:
            log.flush()
            log.seek(0)
            print(log.read())
            raise
        finally:
            if process is not None and process.poll() is None:
                stop(process)
