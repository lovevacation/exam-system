#!/usr/bin/env python3
"""Seed a disposable MySQL instance over HTTP and verify realistic exam and quiz waves."""

import argparse
import base64
from collections import Counter
from concurrent.futures import ThreadPoolExecutor
from contextlib import ExitStack
from datetime import datetime, timedelta, timezone
import json
from math import ceil
import os
from pathlib import Path
import random
import secrets
import subprocess
from tempfile import TemporaryDirectory
from threading import Barrier
import time
from urllib.error import HTTPError
from urllib.parse import urlencode
from urllib.request import Request, urlopen

from smoke_services import free_port, start_services

ROOT = Path(__file__).resolve().parents[1]
TYPES = ("SINGLE", "MULTIPLE", "BOOLEAN")


def utc_now():
    return datetime.now(timezone.utc).replace(tzinfo=None)


def emit(name, **data):
    print(json.dumps({"stage": name, **data}, ensure_ascii=False), flush=True)


def command(*args):
    return subprocess.check_output(args, text=True).strip()


def container(cleanup, port, image, *options):
    name = command("docker", "run", "-d", "--rm", "-p",
                   f"127.0.0.1:{port[0]}:{port[1]}", *options, image)
    cleanup.callback(subprocess.run, ["docker", "stop", name], stdout=subprocess.DEVNULL)
    return name


def statuses(timings):
    counts = dict(Counter(c for c, *_ in timings))
    elapsed = sorted(ms for _, ms, _ in timings)
    return dict(count=len(timings), outcomes=counts, **{
        f"p{p}_ms": round(elapsed[ceil(len(elapsed) * p / 100) - 1], 1)
        for p in (50, 95, 99, 100)})


def wave(label, people, action):
    gate = Barrier(len(people) + 1)

    # Competing requests begin together. Count both HTTP errors and failed business assertions.
    def worker(person):
        gate.wait(timeout=40)
        sent = time.perf_counter()
        try:
            data = action(person)
            outcome = "ok"
        except Exception as error:
            data, outcome = str(error), type(error).__name__
            if isinstance(error, HTTPError):
                outcome = f"HTTP {error.code}"
        return outcome, (time.perf_counter() - sent) * 1000, data

    with ThreadPoolExecutor(max_workers=len(people)) as pool:
        tasks = [pool.submit(worker, person) for person in people]
        gate.wait(timeout=40)
        started = time.perf_counter()
        timings = [task.result() for task in tasks]

    elapsed = time.perf_counter() - started
    emit(label, elapsed_s=round(elapsed, 3), requests_per_s=round(len(people) / elapsed, 1),
         **statuses(timings))
    failures = [(person, value) for person, (outcome, _, value) in zip(people, timings)
                if outcome != "ok"]
    if failures:
        raise AssertionError(f"{label}: {len(failures)} failures, sample {failures[:3]}")
    return dict(zip(people, (value for _, _, value in timings)))


class Api:
    def __init__(self, port, secret):
        self.url = f"http://127.0.0.1:{port}/api"
        self.secret = secret
        self.tokens = {}

    def call(self, path, user=None, data=None, *, method=None, key=None, denied=()):
        headers = {"Content-Type": "application/json"}
        if user:
            headers["Authorization"] = "Bearer " + self.tokens[user]
        if key:
            headers["Idempotency-Key"] = key
        request = Request(self.url + path, None if data is None else json.dumps(data).encode(),
                          headers, method=method)
        try:
            with urlopen(request, timeout=55) as response:
                value = response.read()
                assert not denied, (path, user, f"allowed, expected {denied}")
                return json.loads(value) if value else None
        except HTTPError as error:
            with error:
                text = error.read().decode(errors="replace")
            if error.code in denied:
                return error.code
            error.msg = f"{path}: {text[:220]}"
            raise

    def login(self, user, org=None):
        self.tokens[user] = self.call("/auth/login", data={
            "login": user, "password": self.secret})["accessToken"]
        if org:
            self.call("/auth/organization", user, {"orgId": org}, method="PUT")

    def account(self, user):
        return self.call("/platform/accounts", "platform", {
            "login": user, "password": self.secret})["id"]

    def scan(self, label, path, user, key, expected, **query):
        # Compare the complete traversal with generated IDs to detect omissions and duplicates.
        rows, seen, cursors, timings = [], set(), set(), []
        cursor = ""
        while True:
            start = time.perf_counter()
            page = self.call(path + "?" + urlencode(dict(query, after=cursor, limit=37)), user)
            timings.append(("ok", (time.perf_counter() - start) * 1000, None))
            for row in page["items"]:
                identifier = row[key]
                assert identifier not in seen, (label, "duplicate", identifier)
                seen.add(identifier)
                rows.append(row)
            cursor = page["nextCursor"]
            if not cursor:
                break
            assert cursor not in cursors, (label, "repeated cursor", cursor)
            cursors.add(cursor)
        assert seen == expected, (label, "pagination mismatch", len(seen), len(expected),
                                  len(seen - expected), len(expected - seen))
        emit(label, rows=len(rows), **statuses(timings))
        return rows


def settle(seconds, action):
    until = time.monotonic() + seconds
    while time.monotonic() < until:
        result = action()
        if result:
            return result
        time.sleep(.2)
    raise AssertionError("Settlement did not finish in the allotted time")


def saved_answers(response):
    return {key: {field: value for field, value in answer.items() if value is not None}
            for key, answer in response["attempt"]["answers"].items()}


def verify(api, args):
    rng = random.Random(args.seed)
    admin = "organizer"
    api.login("platform")
    org = api.call("/platform/organizations", "platform", {
        "name": "Scale acceptance", "accountId": api.account(admin)})
    root = org["rootNodeId"]
    base = "/organizations/" + org["id"]
    api.login(admin, org["id"])

    def write(path, data, **options):
        return api.call(base + path, admin, data, **options)

    with ThreadPoolExecutor(max_workers=8) as workers:
        accounts = list(workers.map(api.account, [f"student-{i}" for i in range(args.members)]))
    students = []
    for index, account in enumerate(accounts):
        login = f"student-{index}"
        member = write("/members", {"contextNodeId": root, "accountId": account,
                                     "name": login})["id"]
        students.append((login, member))
    rng.shuffle(students)
    horizon = max(args.waves)
    # Each requested wave gets a complete, distinct roster selector in the same organization.
    coordinates = {}
    for size in args.waves:
        cohort = students[:size]
        node = write("/nodes", {"contextNodeId": root, "parentId": root,
                                "name": f"Class for {size}"})["id"]
        role = write("/roles", {"contextNodeId": root, "nodeId": node, "name": "Student"})["id"]
        coordinates[size] = {"nodeId": node, "roleId": role}
        for _, member in cohort:
            write(f"/roles/{role}/members/{member}", {"contextNodeId": root, "assigned": True},
                  method="PUT")
    for index in range(12):
        node = write("/nodes", {"contextNodeId": root, "parentId": root,
                                "name": f"Other class {index}"})["id"]
        role = write("/roles", {"contextNodeId": root, "nodeId": node, "name": "Student"})["id"]
        for _, member in students[horizon + index::12]:
            write(f"/roles/{role}/members/{member}", {"contextNodeId": root, "assigned": True},
                  method="PUT")
    emit("members", total=len(students), assignment_roles=len(coordinates) + 12)
    with ThreadPoolExecutor(max_workers=8) as workers:
        list(workers.map(lambda row: api.login(row[0], org["id"]), students[:horizon + 1]))
    outsider = students[horizon][0]
    space = write("/spaces", {"contextNodeId": root, "name": "Private question and archive space"})["id"]
    content = {}
    tagged = set()
    for index in range(args.questions):
        kind = TYPES[index % len(TYPES)]
        topic = f"topic-{rng.randrange(8)}"
        body = {"text": f"Question {index} fixture {rng.randrange(1_000_000)}"}
        if kind != "BOOLEAN":
            body["options"] = [{"id": key, "text": f"Choice {key}"} for key in "abcd"]
        answer = {"SINGLE": lambda: {"optionId": rng.choice("abcd")},
                  "MULTIPLE": lambda: {"optionIds": sorted(rng.sample(list("abcd"), 2))},
                  "BOOLEAN": lambda: {"value": rng.choice([True, False])}}[kind]()
        title = f"Scale question {index}"
        tags = [topic]
        if index < 60:
            tags.append("exam-draw")
        draft = write("/question-drafts", {"targetSpaceId": space, "type": kind},
                      key=f"question-{index}")["id"]
        write(f"/question-drafts/{draft}", {"revision": 0, "content": {
            "type": kind, "title": title, "tags": tags, "body": body, "solution": answer}}, method="PUT")
        created = write(f"/question-drafts/{draft}/complete", {"revision": 1})
        content[created["questionId"]] = answer
        if topic == "topic-3":
            tagged.add(created["questionId"])
        if (index + 1) % 200 == 0:
            emit("question_seed", done=index + 1)
    bank = f"{base}/spaces/{space}/questions"
    api.scan("question_pages", bank, admin, "questionId", set(content))
    api.scan("question_filter_pages", bank, admin, "questionId", tagged, tag="topic-3")
    api.call(bank, outsider, denied=(403, 404))

    paper = write("/papers", {"title": "Scale paper"}, key="paper")["id"]
    paper_path = f"/papers/{paper}"
    structure = {"sources": [{"spaceId": space}], "sections": [
        {"id": "objective", "title": "Objective", "groups": [
            {"id": kind.lower(), "type": kind, "count": count, "maxScore": 5, "tags": ["exam-draw"]}
            for kind, count in zip(TYPES, (12, 4, 4))]}]}
    write(paper_path + "/structure", {"revision": 0, "title": "Scale paper", "structure": structure},
          method="PUT")
    preview = write(paper_path + "/fill-preview", {"revision": 1, "seed": args.seed})
    assert preview["feasible"] and preview["pendingCount"] == 20
    write(paper_path + "/fill", {"revision": 1, "seed": args.seed,
                                 "expectedPoolDigest": preview["poolDigest"]})
    draft = api.call(base + paper_path + "/snapshot-draft", admin)
    snapshot = write(paper_path + "/snapshots", draft)
    answers = {item["position"]: content[item["questionId"]] for item in draft["snapshot"]["items"]}
    assert len(answers) == 20 and snapshot["maxScore"] == 100
    exams, quizzes = base + "/exams", base + "/layer-tasks/quizzes"

    def config(size, start, end):
        return {"title": f"Exam for {size}", "snapshotId": snapshot["id"],
                "startAt": start.isoformat(), "endAt": end.isoformat(),
                "durationMinutes": 2, "selectors": [coordinates[size]]}

    drafts = set()
    later = utc_now() + timedelta(days=1)
    for index in range(args.drafts):
        draft = api.call(exams, admin, {"contextId": root,
                         "config": config(rng.choice(args.waves), later, later + timedelta(hours=1))},
                         key=f"draft-{index}")
        drafts.add(draft["id"])
    api.scan("exam_draft_pages", exams, admin, "id", drafts, contextId=root)

    records = []
    for round_no, size in enumerate([horizon] * args.history + args.waves):
        people = dict(students[:size])
        label = f"formal_{size}_{round_no + 1}"
        now = utc_now().replace(microsecond=0)
        start = now + timedelta(seconds=4)
        end = start + timedelta(seconds=args.exam_window)
        exam = api.call(exams, admin, {"contextId": root, "config": config(size, start, end)},
                        key=label)
        exam_path = exams + "/" + exam["id"]
        candidates = api.call(exam_path + "/candidate-preview", admin, {"revision": 0})
        assert candidates["count"] == size
        begin = time.perf_counter()
        published = api.call(exam_path + "/publish", admin, {
            "revision": 0, "expectedRosterDigest": candidates["digest"]})
        emit(label + "_publish", roster=size, ms=round((time.perf_counter() - begin) * 1000, 1))
        api.scan(label + "_roster_pages", exam_path + "/candidates", admin,
                 "memberId", set(people.values()))
        api.call(exam_path + "/my-entry", outsider, denied=(403, 404))
        time.sleep(max(0, (start - utc_now()).total_seconds() + .1))

        def start_exam(person):
            result = api.call(exam_path + "/attempt/start", person, {})
            assert result["attempt"]["revision"] == 0
            return result

        def save_exam(person):
            result = api.call(exam_path + "/attempt/answers", person,
                              {"revision": 0, "answers": selected[person]}, method="PUT")
            assert result["accepted"] and result["attempt"]["revision"] == 1
            assert saved_answers(result) == selected[person]
            return result

        selected = {person: {key: answers[key] for key in
                    rng.sample(list(answers), rng.randint(5, 20))} for person in people}

        def submit_exam(person):
            result = api.call(exam_path + "/attempt/submit", person, {"revision": 1, "answers": {}})
            assert result["accepted"] and result["attempt"]["state"] == "SUBMITTED"
            return result

        wave(label + "_start", people, start_exam)
        wave(label + "_save", people, save_exam)
        sent = time.perf_counter()
        wave(label + "_submit", people, submit_exam)
        own = next(iter(people))
        expected_scores = {member: 5 * len(selected[person]) for person, member in people.items()}

        # A submission receipt can precede background scoring. Poll the actual results API.
        def all_ready():
            cursor, count = "", 0
            while True:
                page = api.call(exam_path + "/results?" + urlencode({"limit": 100, "after": cursor}), admin)
                count += sum(row["gradingState"] == "FINAL" for row in page["items"])
                cursor = page["nextCursor"]
                if not cursor or count >= size:
                    return count == size

        settle(55, all_ready)
        emit(label + "_grades_observed", seconds=round(time.perf_counter() - sent, 3), rows=size)
        rows = api.scan(label + "_result_pages", exam_path + "/results", admin,
                        "ownerMemberId", set(expected_scores))
        assert all(row["totalScore"] == expected_scores[row["ownerMemberId"]] and
                   row["maxScore"] == 100 and len(row["items"]) == 20 for row in rows)
        api.call(exam_path + "/results", own, denied=(403, 404))
        api.call(exam_path + "/my-result", outsider, denied=(403, 404))
        records.append((exam_path, published["revision"], end, expected_scores, own,
                        people[own], {row["id"] for row in rows}))

    for size in args.waves:
        people = dict(students[:size])
        label = f"quiz_{size}"
        now = utc_now().replace(microsecond=0)
        begin = time.perf_counter()
        quiz = api.call(quizzes, admin, {"contextId": root, "snapshotId": snapshot["id"],
                        "title": f"Quiz for {size}", "opensAt": now.isoformat(),
                        "closesAt": (now + timedelta(minutes=4)).isoformat(), "durationMinutes": 2,
                        "questionCount": 5, "maxAttempts": 2, "redraw": True,
                        "selectors": [coordinates[size]]}, key=label)
        emit(label + "_publish", roster=size, ms=round((time.perf_counter() - begin) * 1000, 1))
        path = quizzes + "/" + quiz["id"]
        api.call(path + "/attempts", outsider, {}, denied=(403, 404))

        def start_quiz(person):
            result = api.call(path + "/attempts", person, {})
            assert result["attempt"]["revision"] == 0
            return path + "/attempts/" + result["attempt"]["id"]

        runs = wave(label + "_start", people, start_quiz)
        papers = wave(label + "_paper", people, lambda person: api.call(runs[person] + "/paper", person))
        positions = {person: [item["position"] for item in paper["items"]]
                     for person, paper in papers.items()}
        assert all(len(set(draw)) == 5 for draw in positions.values())
        selected = {person: {key: answers[key] for key in rng.sample(draw, rng.randint(1, 5))}
                    for person, draw in positions.items()}
        emit(label + "_draws", distinct_draws=len({tuple(sorted(draw)) for draw in positions.values()}))
        own, second = list(people)[:2]
        api.call(runs[own], second, denied=(403, 404))

        def save_quiz(person):
            result = api.call(runs[person] + "/answers", person,
                              {"revision": 0, "answers": selected[person]}, method="PUT")
            assert result["accepted"] and saved_answers(result) == selected[person]
            return result

        def submit_quiz(person):
            result = api.call(runs[person] + "/submit", person, {"revision": 1, "answers": {}})
            assert result["accepted"] and result["attempt"]["state"] == "SUBMITTED"
            return result

        wave(label + "_save", people, save_quiz)
        wave(label + "_submit", people, submit_quiz)
        submit_quiz(own)
        participants = api.scan(label + "_participant_pages", path + "/participants", admin,
                                "memberId", set(people.values()))
        by_member = {member: len(selected[person]) for person, member in people.items()}
        assert all(len(row["attempts"]) == 1 and row["attempts"][0]["score"] ==
                   by_member[row["memberId"]] for row in participants)

    for exam_path, _, end, expected_scores, own, member, _ in records:
        time.sleep(max(0, (end - utc_now()).total_seconds() + .1))
        staff = api.call(exam_path + "/result-policy", admin)
        api.call(exam_path + "/result-policy", admin,
                 {"revision": staff["revision"], "mode": "SCORE"}, method="PUT")
        mine = api.call(exam_path + "/my-result", own)
        assert mine["access"] == "SCORE" and mine["result"]["totalScore"] == expected_scores[member]
        assert not mine.get("answers") and not mine.get("questions")

    exam_path, revision, _, expected_scores, own, _, original_ids = records[-1]
    began = time.perf_counter()
    api.call(exam_path + "/archive", admin, {"revision": revision, "spaceId": space})
    emit("archive", results=len(expected_scores), ms=round((time.perf_counter() - began) * 1000, 1))
    before = api.scan("archive_result_pages", exam_path + "/archived-results", admin,
                      "ownerMemberId", set(expected_scores))
    assert {row["id"] for row in before} == original_ids
    mine = api.call(exam_path + "/my-result", own)
    assert mine["result"]["id"] in {row["id"] for row in before}
    api.call(exam_path + "/archived-results", outsider, denied=(403, 404))
    emit("pass", history_rounds=args.history, formal_results=args.history * horizon + sum(args.waves),
         quiz_results=sum(args.waves), permission_probes="passed", archive_rows=len(before))


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--seed", type=int, default=20261124)
    parser.add_argument("--members", type=int, default=384)
    parser.add_argument("--questions", type=int, default=1200)
    parser.add_argument("--drafts", type=int, default=80)
    parser.add_argument("--history", type=int, default=2)
    parser.add_argument("--waves", type=int, nargs="+", default=[64, 256])
    parser.add_argument("--exam-window", type=int, default=60,
                        help="Seconds allowed after start for each formal exam")
    parser.add_argument("--server-log", type=Path, default=Path("/tmp/exam-scale-server.log"))
    args = parser.parse_args()
    if (min(args.waves) < 2 or max(args.waves) >= args.members or len(args.waves) != len(set(args.waves))
            or args.questions < 60 or min(args.drafts, args.history) < 0 or args.exam_window < 10):
        parser.error("require distinct waves >= 2, members > largest wave, questions >= 60, "
                     "drafts/history >= 0 and exam window >= 10 seconds")
    secret = secrets.token_urlsafe(24)
    db_secret = secrets.token_hex(24)
    private = subprocess.check_output(["openssl", "genpkey", "-algorithm", "ED25519", "-outform", "DER"])
    public = subprocess.check_output(["openssl", "pkey", "-inform", "DER", "-pubout", "-outform", "DER"],
                                     input=private)
    mysql_port, redis_port, port = [free_port() for _ in range(3)]
    with TemporaryDirectory(prefix="exam-scale-") as directory, ExitStack() as cleanup:
        password = Path(directory) / "db-password"
        password.touch(mode=0o600)
        password.write_text(db_secret)
        mysql = container(cleanup, (mysql_port, 3306), "mysql:8.4", "-v",
                          f"{password}:/run/secrets/db:ro",
                          "-e", "MYSQL_ROOT_PASSWORD_FILE=/run/secrets/db", "-e", "MYSQL_DATABASE=exam")
        container(cleanup, (redis_port, 6379), "redis:7.4-alpine")
        settle(70, lambda: subprocess.run(
            ["docker", "exec", mysql, "mysqladmin", "ping", "--protocol=tcp", "-h127.0.0.1"],
            capture_output=True).returncode == 0)
        env = dict(os.environ, PORT=str(port), EXAM_PLATFORM_LOGIN="platform",
                   EXAM_PLATFORM_PASSWORD=secret,
                   EXAM_DB_URL=f"jdbc:mysql://127.0.0.1:{mysql_port}/exam?allowPublicKeyRetrieval=true&useSSL=false",
                   EXAM_DB_USER="root", EXAM_DB_PASSWORD=db_secret, EXAM_SMOKE_SESSION="true",
                   EXAM_CACHE_ENABLED="true", SPRING_DATA_REDIS_HOST="127.0.0.1",
                   SPRING_DATA_REDIS_PORT=str(redis_port), EXAM_SUBMISSION_QUEUE_ENABLED="true",
                   EXAM_AUTH_PRIVATE_KEY=base64.b64encode(private).decode(),
                   EXAM_AUTH_PUBLIC_KEY=base64.b64encode(public).decode())
        with args.server_log.open("w") as log:
            start_services(ROOT, directory, env, log, cleanup)
            emit("ready", seed=args.seed, questions=args.questions, members=args.members,
                 drafts=args.drafts, history=args.history, waves=args.waves)
            verify(Api(port, secret), args)


if __name__ == "__main__":
    main()
