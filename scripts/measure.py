#!/usr/bin/env python3
"""조건마다 앱과 외부 서버를 새로 띄우고, 부하를 보낸 뒤 결과를 reports/ 에 한 줄씩 쌓는다.

사용: scripts/measure.py <slow|flaky|stopped|late|smoke> [회차 수]
"""
import json
import os
import subprocess
import sys
import time
import urllib.request

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
SLOW = ["NONE", "POOL", "TIMEOUT", "RETRY_NOW", "RETRY_BACKOFF", "BREAKER", "BULKHEAD", "OUTSIDE"]

# (비교 대상, 초당 생성 요청, 대조 여부)
PLANS = {
    "slow": [(d, rate, False) for rate in (8, 24) for d in SLOW],
    "flaky": [(d, 8, False) for d in ("TIMEOUT", "RETRY_NOW", "RETRY_BACKOFF")],
    "stopped": [(d, 24, False) for d in ("TIMEOUT", "BREAKER")],
    "late": [("TIMEOUT", 8, False), ("RETRY_BACKOFF", 8, False), ("RETRY_KEY", 8, False), ("RETRY_KEY", 8, True)],
}


def compose(*args, **env):
    subprocess.run(["docker", "compose", *args], cwd=ROOT, check=True, timeout=180,
                   env={**os.environ, **env}, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)


def get(url):
    with urllib.request.urlopen(url, timeout=5) as r:
        return json.load(r)


def wait_ready():
    deadline = time.time() + 60
    while True:
        try:
            return get("http://localhost:18080/containers")
        except OSError:
            if time.time() > deadline:
                raise
            time.sleep(0.3)


def measure(situation, device, rate, reconcile, round_no):
    env = {"DEVICE": device, "RECONCILE": str(reconcile).lower()}
    compose("up", "-d", "--force-recreate", "--no-deps", "external", "app", **env)
    wait_ready()
    seconds, recover = (34, 18) if situation == "stopped" else (25, 0)
    compose("run", "--rm", "-e", f"CREATE_RATE={rate}", "-e", f"MODE={situation}", "-e", f"SECONDS={seconds}",
            "-e", f"RECOVER_AT={recover}", "-e", "OUT=load.json", "load", "run", "-q", "/load/load.js", **env)
    if situation == "late":
        time.sleep(8)  # 늦은 응답과 대조가 끝나기를 기다린다
    app, external = get("http://localhost:18080/stats"), get("http://localhost:19090/stats")
    with open(f"{ROOT}/runs/load.json") as f:
        load = json.load(f)
    known = set(app.pop("externalIds"))
    left = {c: r for c, r in external.pop("containers").items() if c not in known}
    return {"situation": situation, "device": device, "rate": rate, "reconcile": reconcile, "round": round_no,
            "load": load, "app": app, "external": external, "onlyExternal": len(left),
            "onlyExternalRequests": len(set(left.values())), "saved": len(known)}


def main():
    situation = sys.argv[1]
    rounds = int(sys.argv[2]) if len(sys.argv) > 2 else 3
    os.makedirs(f"{ROOT}/runs", exist_ok=True)
    compose("up", "-d", "--build", "--wait", "db")
    compose("build")
    smoke = situation == "smoke"
    plan = [("slow", *PLANS["slow"][0]), ("late", "RETRY_KEY", 8, True)] if smoke else \
        [(situation, *p) for p in PLANS[situation]]
    path = f"{ROOT}/runs/smoke.jsonl" if smoke else f"{ROOT}/reports/{situation}.jsonl"
    for round_no in range(1, (1 if smoke else rounds) + 1):
        # 회차마다 순서를 뒤집어 앞뒤 조건의 영향이 한쪽에 몰리지 않게 한다
        for item in plan if round_no % 2 else reversed(plan):
            result = measure(*item, round_no)
            with open(path, "a") as f:
                f.write(json.dumps(result, ensure_ascii=False) + "\n")
            judge = result["load"]["list"]["judge"]
            print(time.strftime("%T"), round_no, *item, "목록 p99", round(judge["p99"]), "ms 실패", judge["failed"],
                  "/", judge["requests"], "보내지 못함", result["load"]["dropped"], flush=True)
    compose("down", "-v")


main()
