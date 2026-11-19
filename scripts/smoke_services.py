"""Start the four service jars and the API gateway for the HTTP smoke test."""
from pathlib import Path
import os
import socket
import subprocess
import time
import zipfile


def stop_process(process):
    if process.poll() is None:
        process.terminate()
        try:
            process.wait(timeout=20)
        except subprocess.TimeoutExpired:
            process.kill()
            process.wait()


def free_port():
    with socket.socket() as sock:
        sock.bind(('127.0.0.1', 0))
        return sock.getsockname()[1]


def wait_port(process, port):
    for _ in range(240):
        if process.poll() is not None:
            raise RuntimeError(f'Service on port {port} exited before startup')
        try:
            with socket.create_connection(('127.0.0.1', port), timeout=.25):
                return
        except OSError:
            time.sleep(.25)
    raise RuntimeError(f'Service on port {port} did not start')


def start_services(root, directory, env, log, cleanup):
    java = env.get('JAVA', 'java')
    gateway_env = dict(env, GATEWAY_PORT=env['PORT'], XDG_DATA_HOME=directory + '/caddy-data',
                       XDG_CONFIG_HOME=directory + '/caddy-config')
    gateway_env.pop('EXAM_AUTH_PRIVATE_KEY', None)
    modules = {'ORG': 'es-organization', 'SPACE': 'es-space',
               'QUESTION': 'es-questionbase', 'EXAM': 'es-exam'}
    jars = {key: next((root / module / 'target').glob('*-service.jar'))
            for key, module in modules.items()}

    def launch(args, settings):
        p = subprocess.Popen(args, cwd=directory, env=settings, stdout=log, stderr=log)
        cleanup.callback(stop_process, p)
        return p

    db_url = env['EXAM_DB_URL']
    if db_url.startswith('jdbc:h2:'):
        # Use the exact H2 version packaged with the application, over loopback TCP.
        driver = Path(directory) / 'h2.jar'
        with zipfile.ZipFile(jars['ORG']) as jar:
            entry = next(n for n in jar.namelist() if n.startswith('BOOT-INF/lib/h2-'))
            driver.write_bytes(jar.read(entry))
        subprocess.run([java, '-cp', str(driver), 'org.h2.tools.Shell', '-url', env['EXAM_DB_URL'],
                        '-user', env['EXAM_DB_USER'], '-password', env['EXAM_DB_PASSWORD'],
                        '-sql', 'SELECT 1'], check=True, stdout=log, stderr=log)
        db_port = free_port()
        db = launch([java, '-cp', str(driver), 'org.h2.tools.Server', '-tcp', '-tcpPort',
                     str(db_port), '-baseDir', directory], env)
        wait_port(db, db_port)
        db_url = f'jdbc:h2:tcp://127.0.0.1:{db_port}/./db'
    endpoints = {}
    for key, jar in jars.items():
        port = free_port()
        settings = dict(env, PORT=str(port), SERVER_ADDRESS='127.0.0.1',
                        EXAM_DB_URL=db_url)
        if env.get('EXAM_SMOKE_SESSION') == 'true':
            settings['EXAM_AUTH_MODE'] = 'gateway' if key == 'ORG' else 'upstream'
            settings['EXAM_AUTH_AUDIENCE'] = key.lower()
            if key != 'ORG':
                settings.pop('EXAM_AUTH_PRIVATE_KEY', None)
        if key != 'ORG':
            settings.pop('EXAM_PLATFORM_LOGIN', None)
            settings.pop('EXAM_PLATFORM_PASSWORD', None)
        process = launch([java, '-Xmx192m', '-jar', str(jar)], settings)
        wait_port(process, port)
        endpoints[key] = f'http://127.0.0.1:{port}/api'
        gateway_env[key + '_UPSTREAM'] = f'127.0.0.1:{port}'
    gateway = launch([os.environ.get('CADDY', 'caddy'), 'run', '--config',
                      str(root / 'es-gateway' / ('Caddyfile.session' if env.get('EXAM_SMOKE_SESSION') == 'true' else 'Caddyfile'))], gateway_env)
    wait_port(gateway, int(env['PORT']))
    return endpoints
