#!/usr/bin/env python3
"""회차 JSON을 검사해 저장소에 넣고, 이틀 지난 회차를 지우고, index.json·seen.json을 다시 만든다.

사용법:  python3 tools/publish.py 회차.json          (검사 + 파일 반영)
         python3 tools/publish.py 회차.json --push   (검사 + 반영 + commit + push)
"""
import datetime as dt
import hashlib
import json
import pathlib
import re
import subprocess
import sys
import time

ROOT = pathlib.Path(__file__).resolve().parent.parent
ED = ROOT / "editions"
KEEP_DAYS = 2      # 날짜가 이틀 넘게 지난 회차는 삭제
SEEN_DAYS = 7      # 중복 방지용 제목 기록은 7일
KST = dt.timezone(dt.timedelta(hours=9))


def check(e):
    err = []

    def need(ok, msg):
        if not ok:
            err.append(msg)

    def text(v):
        return isinstance(v, str) and v.strip() != ""

    def links(lst, where, required=True):
        if not isinstance(lst, list) or (required and not lst):
            err.append(f"{where}: 출처 링크 s가 없음")
            return
        for l in lst:
            need(isinstance(l, dict) and text(l.get("t")) and str(l.get("u", "")).startswith("http"),
                 f"{where}: 링크 형식 오류 {l}")

    try:
        d = dt.date.fromisoformat(e.get("date", ""))
    except (ValueError, TypeError):
        return ["date는 YYYY-MM-DD 형식이어야 함"]
    need(e.get("edition") in ("아침", "저녁"), "edition은 '아침' 또는 '저녁'")
    want = f"{d}-{1 if e.get('edition') == '아침' else 2}"
    need(e.get("key") == want, f"key는 {want} 이어야 함")
    need(text(e.get("label")), "label 없음")
    need(text(e.get("summary")), "summary 없음")

    st = e.get("stock") or {}
    m = st.get("macro") or {}
    need(isinstance(m.get("lines"), list) and len(m["lines"]) >= 5, "stock.macro.lines가 5줄 미만")
    for l in m.get("lines") or []:
        need(isinstance(l, dict) and text(l.get("k")) and text(l.get("v")), f"macro 줄 형식 오류 {l}")
    need(text(m.get("change")), "stock.macro.change 없음")
    links(m.get("s"), "macro")
    t3 = st.get("top3") or {}
    need(text(t3.get("period")), "stock.top3.period(집계 기간) 없음")
    need(isinstance(t3.get("rows"), list) and len(t3["rows"]) == 3, "stock.top3.rows는 3개여야 함(서학개미 TOP3 필수)")
    for r in t3.get("rows") or []:
        need(isinstance(r, dict) and text(r.get("n")) and text(r.get("amt")) and text(r.get("b")), f"top3 행 형식 오류 {r}")
    links(t3.get("s"), "top3")

    for sec in ("stock", "politics", "world"):
        items = (e.get(sec) or {}).get("items")
        if not isinstance(items, list) or not items:
            err.append(f"{sec}.items 없음")
            continue
        for i, it in enumerate(items, 1):
            need(text(it.get("t")) and text(it.get("b")), f"{sec} {i}번: t 또는 b 없음")
            links(it.get("s"), f"{sec} {i}번")
    # 말투: 뉴스 앵커체(~했습니다)만. 필요·주요·수요 같은 명사는 걸리지 않는다
    def tone(x, where):
        if isinstance(x, dict):
            for k, v in x.items():
                if k not in ("s", "u"):
                    tone(v, f"{where}.{k}")
        elif isinstance(x, list):
            for i, v in enumerate(x, 1):
                tone(v, f"{where}[{i}]")
        elif isinstance(x, str):
            bad = re.findall(r"\S*(?:[어아해에예돼봐줘와워나가서내세져려혀쳐여겨켜춰커러대네군]요|죠)(?![가-힣])", x)
            need(not bad, f"{where}: '~요' 말투 {bad[:5]} → '~습니다'로")
    tone(e, "회차")
    return err


def write(path, obj):
    path.write_text(json.dumps(obj, ensure_ascii=False, separators=(",", ":")), encoding="utf-8")


def apply(e):
    ED.mkdir(exist_ok=True)
    e.pop("rev", None)
    e.pop("opinion", None)  # Deep Read는 더 이상 올리지 않음
    e["rev"] = hashlib.sha1(json.dumps(e, ensure_ascii=False, sort_keys=True).encode()).hexdigest()[:10]
    write(ED / f"{e['key']}.json", e)

    today = max(dt.datetime.now(KST).date(), dt.date.fromisoformat(e["date"]))
    index = []
    for f in sorted(ED.glob("*.json"), reverse=True):
        x = json.loads(f.read_text(encoding="utf-8"))
        if (today - dt.date.fromisoformat(x["date"])).days > KEEP_DAYS:
            f.unlink()
            print("삭제:", f.name)
            continue
        index.append({
            "key": x["key"], "date": x["date"], "edition": x["edition"], "label": x["label"],
            "summary": x["summary"], "rev": x["rev"],
            "n": {s: len(x[s]["items"]) for s in ("stock", "politics", "world")},
        })
    write(ROOT / "index.json", {"updated": int(time.time()), "editions": index})

    seen_f = ROOT / "seen.json"
    seen = json.loads(seen_f.read_text(encoding="utf-8")) if seen_f.exists() else []
    seen = [s for s in seen if s["key"] != e["key"]
            and (today - dt.date.fromisoformat(s["key"][:10])).days <= SEEN_DAYS]
    seen.insert(0, {
        "key": e["key"],
        "macro": e["stock"]["macro"]["lines"],
        "top3": {"period": e["stock"]["top3"]["period"], "rows": [r["n"] + " " + r["amt"] for r in e["stock"]["top3"]["rows"]]},
        "titles": {s: [i["t"] for i in e[s]["items"]] for s in ("stock", "politics", "world")},
    })
    seen.sort(key=lambda s: s["key"], reverse=True)
    write(seen_f, seen)


def git(*a, ok=False):
    r = subprocess.run(["git", "-C", str(ROOT), *a], capture_output=True, text=True)
    if r.returncode and not ok:
        sys.exit(f"git {' '.join(a)} 실패:\n{r.stdout}{r.stderr}")
    return r


def main():
    e = json.loads(pathlib.Path(sys.argv[1]).read_text(encoding="utf-8"))
    err = check(e)
    if err:
        sys.exit("검사 실패 — 아래를 고친 뒤 다시 실행:\n- " + "\n- ".join(err))
    if "--push" not in sys.argv:
        apply(e)
        print("반영 완료(push 안 함):", e["key"])
        return
    for wait in (0, 5, 15, 30):
        time.sleep(wait)
        git("fetch", "origin", "+refs/heads/main:refs/remotes/origin/main")
        git("checkout", "-q", "-B", "main", "origin/main")
        apply(e)
        git("add", "-A", "editions", "index.json", "seen.json")
        if git("diff", "--cached", "--quiet", ok=True).returncode == 0:
            print("바뀐 내용 없음")
            return
        git("commit", "-q", "-m", f"{e['label']} {e['edition']}판")
        r = git("push", "origin", "main", ok=True)
        if r.returncode == 0:
            print("업로드 완료:", e["key"])
            return
        print("push 재시도:", r.stderr.strip())
        git("reset", "-q", "--hard", "origin/main")
    sys.exit("push 실패")


if __name__ == "__main__":
    main()
