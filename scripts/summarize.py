#!/usr/bin/env python3
"""reports/*.jsonl 을 조건별로 묶어 회차마다의 값을 한 줄로 보여 준다. 사용: scripts/summarize.py"""
import glob
import json
import os
from collections import defaultdict

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
for path in sorted(glob.glob(f"{ROOT}/reports/*.jsonl")):
    groups = defaultdict(list)
    for line in open(path):
        r = json.loads(line)
        groups[r["device"], r["rate"], r["reconcile"]].append(r)
    print(f"\n## {os.path.basename(path)}")
    for (device, rate, reconcile), rows in groups.items():
        rows.sort(key=lambda r: r["round"])
        judge = [r["load"]["list"]["judge"] for r in rows]
        change = [r["load"]["list"]["change"] for r in rows]
        create = [r["load"]["create"]["judge"] for r in rows]
        mode = rows[0]["situation"]
        ok = [j["p99"] <= 200 and j["failed"] == 0 for j in judge]
        print(f"{device}{'+대조' if reconcile else ''} {rate}/s",
              "막음" if all(ok) else "막지 못함" if not any(ok) else "보류",
              "| 목록 p99", [round(j["p99"], 1) for j in judge], "실패", [j["failed"] for j in judge], "/", judge[0]["requests"],
              "| 직후 목록 p99", [round(j["p99"]) for j in change], "실패", [j["failed"] for j in change],
              "| 생성 실패", [f"{c['failed']}/{c['requests']}" for c in create], "p99", [round(c["p99"]) for c in create],
              "| 외부 호출", [r["external"]["calls"].get(mode) for r in rows],
              "| 최대 점유 ms", [r["app"]["pool"]["maxHeldMillis"] for r in rows],
              "| 미처리", [r["app"]["pending"] for r in rows],
              "| 외부에만", [r["onlyExternal"] for r in rows], "요청", [r["onlyExternalRequests"] for r in rows],
              "대조 삭제", [r["app"]["reconcileDeleted"] for r in rows],
              "| 보내지 못함", [r["load"]["dropped"] for r in rows])
        if device == "BREAKER":
            for r in rows:
                at = r["external"]["modeAt"]
                start = at[mode]
                print("   전환(초)", [(round((int(t.split()[0]) - start) / 1000, 2), t.split()[1]) for t in r["app"]["breaker"]],
                      "회복", round((at["normal"] - start) / 1000, 2) if "normal" in at else None)
