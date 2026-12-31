"""주요 일정 표(calendar.json): 조각(patch)을 검사해 합치고, 지난 일정을 정리한다.

조각 형식 (바뀐 것만 넣는다. id가 같으면 준 칸만 덮어쓰고, 없으면 새로 넣는다)
{"rates":  [{"id":"fed","n":"미국 연준","v":"4.00~4.25%","p":"12/9 0.25%p 인상","u":"https://..."}],
 "inds":   [{"id":"uscpi","n":"미국 CPI","k":"짧은 이름(선택)","ref":"11월","v":"3.7%","p":"직전 3.8%","u":"https://..."}],
 "events": [{"id":"uscpi-2027-01","d":"2027-01-13","t":"22:30","c":"지표","n":"미국 12월 CPI","i":["uscpi","uscorecpi"],
             "st":"확정","dt":"날짜를 모를 때만 '1월 말'","x":"참고 한 줄(선택)","r":"결과(발표 뒤)","u":"https://..."}],
 "remove": ["지울 id"]}
날짜·시각은 모두 한국 시간. c는 금리·지표·실적·기타, st는 확정·예상. i는 그 일정에서 새로 나오는 rates/inds의 id.
"""
import datetime as dt
import json
import re

KEEP_PAST = 7  # 지난 일정은 결과와 함께 7일만 둔다
KEYS = {"rates": {"id", "n", "v", "p", "u"}, "inds": {"id", "n", "k", "ref", "v", "p", "u"},
        "events": {"id", "d", "t", "dt", "c", "n", "i", "st", "x", "r", "u"}}
MUST = {"rates": ("n", "v", "u"), "inds": ("n", "ref", "v", "u"), "events": ("d", "c", "n", "st", "u")}


def load(path):
    if path.exists():
        return json.loads(path.read_text(encoding="utf-8"))
    return {"rates": [], "inds": [], "events": []}


def merge(cal, patch, today):
    """(합친 결과, 오류 목록)"""
    err = [f"모르는 칸 {k}" for k in patch if k not in (*KEYS, "remove")]
    out = {}
    gone = set(patch.get("remove") or [])
    known = {x["id"] for k in KEYS for x in cal[k]}
    err += [f"remove: 없는 id {i}" for i in gone - known]
    for kind in KEYS:
        rows = {x["id"]: dict(x) for x in cal[kind] if x["id"] not in gone}
        for x in patch.get(kind) or []:
            if not isinstance(x, dict) or not x.get("id"):
                err.append(f"{kind}: id 없는 항목 {x}")
                continue
            rows.setdefault(x["id"], {}).update(x)
            rows[x["id"]] = {k: v for k, v in rows[x["id"]].items() if v not in ("", None, [])}
        out[kind] = list(rows.values())
    ids = {x["id"] for k in ("rates", "inds") for x in out[k]}
    for kind in KEYS:
        for x in out[kind]:
            w = f"{kind} {x['id']}"
            err += [f"{w}: 모르는 칸 {k}" for k in set(x) - KEYS[kind]]
            err += [f"{w}: {k} 없음" for k in MUST[kind] if not x.get(k)]
            err += [f"{w}: {k}는 글자여야 함" for k, v in x.items() if k != "i" and not isinstance(v, str)]
            if not str(x.get("u", "")).startswith("https://"):
                err.append(f"{w}: u는 https 주소")
    for x in out["events"]:
        w = f"events {x['id']}"
        try:
            dt.date.fromisoformat(x.get("d", ""))
        except (ValueError, TypeError):
            err.append(f"{w}: d는 YYYY-MM-DD")
            continue
        if x.get("t") and not re.fullmatch(r"([01]\d|2[0-3]):[0-5]\d", x["t"]):
            err.append(f"{w}: t는 HH:MM")
        if x.get("c") not in ("금리", "지표", "실적", "기타"):
            err.append(f"{w}: c는 금리·지표·실적·기타")
        if x.get("st") not in ("확정", "예상"):
            err.append(f"{w}: st는 확정·예상")
        if x.get("dt") and x.get("st") == "확정":
            err.append(f"{w}: 날짜가 확정이면 dt를 빈 문자열로 지울 것")
        err += [f"{w}: i에 없는 id {i}" for i in x.get("i", []) if i not in ids]
    if not err:
        old = today - dt.timedelta(days=KEEP_PAST)
        out["events"] = sorted((x for x in out["events"] if dt.date.fromisoformat(x["d"]) >= old),
                               key=lambda x: (x["d"], bool(x.get("dt")), x.get("t", ""), x["id"]))
    return out, err


def todo(cal, now):
    """이번에 확인할 일정: 결과가 비었거나, 45일 안인데 날짜가 확정되지 않은 것"""
    today, clock = now.date().isoformat(), now.strftime("%H:%M")
    soon = (now.date() + dt.timedelta(days=45)).isoformat()
    past = [x for x in cal["events"] if not x.get("r") and x["c"] != "기타" and not x.get("dt")
            and (x["d"] < today or x["d"] == today and x.get("t", "23:59") <= clock)]
    vague = [x for x in cal["events"] if x["st"] == "예상" and x["d"] <= soon]
    return past, vague
