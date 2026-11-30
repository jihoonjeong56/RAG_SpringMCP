"""검색 품질 평가 스크립트 (표준 라이브러리만 사용)
사용: python run_eval.py --questions questions_sample.json --label sample
"""
import argparse
import json
import statistics
import sys
import unicodedata
import urllib.error
import urllib.parse
import urllib.request
from datetime import datetime
from pathlib import Path

KS = (1, 3, 5, 10)


def norm(text):
    """유니코드 정규화 후 모든 공백 제거 (줄바꿈 때문에 문구가 끊겨도 매칭되게 함)"""
    return "".join(unicodedata.normalize("NFC", text or "").split())


def search(base, query, k):
    params = urllib.parse.urlencode({"q": query, "k": k, "full": "true"})
    with urllib.request.urlopen(f"{base}/admin/search?{params}", timeout=180) as resp:
        return json.loads(resp.read().decode("utf-8"))


def first_rank(results, predicate):
    """조건을 만족하는 첫 결과의 순위(1부터), 없으면 None"""
    for i, r in enumerate(results, 1):
        if predicate(r):
            return i
    return None


def metrics(ranks):
    n = len(ranks)
    out = {f"hit@{k}": sum(1 for r in ranks if r and r <= k) / n for k in KS}
    out["MRR"] = sum(1 / r for r in ranks if r) / n
    return out


def print_line(name, rows):
    s = metrics([r["subject_rank"] for r in rows])
    p = metrics([r["phrase_rank"] for r in rows])
    cells = "  ".join(f"{k}={s[k] * 100:5.1f}/{p[k] * 100:5.1f}" for k in ("hit@1", "hit@3", "hit@5", "hit@10"))
    print(f"{name:<16} n={len(rows):<3} {cells}  MRR={s['MRR']:.3f}/{p['MRR']:.3f}")
    return {"name": name, "n": len(rows), "subject": s, "phrase": p}


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--questions", required=True)
    ap.add_argument("--base", default="http://localhost:8080")
    ap.add_argument("--k", type=int, default=10)
    ap.add_argument("--split", default="dev", choices=["dev", "test", "all"])
    ap.add_argument("--label", default="run")
    args = ap.parse_args()

    try:
        sys.stdout.reconfigure(encoding="utf-8")
    except Exception:
        pass

    questions = json.loads(Path(args.questions).read_text(encoding="utf-8"))
    if args.split != "all":
        questions = [q for q in questions if q.get("split") == args.split]
    if args.split == "test":
        print("[주의] test 세트는 튜닝이 끝난 뒤 최종 확인에만 사용하세요.")

    valid = []
    for q in questions:
        missing = [k for k in ("id", "question", "source", "gold_phrase") if not q.get(k)]
        if missing:
            print(f"[건너뜀] id={q.get('id')} 필수 항목 없음: {missing}")
        else:
            valid.append(q)
    if not valid:
        sys.exit("평가할 질문이 없습니다.")

    try:
        search(args.base, "워밍업", 1)   # 모델 로딩 시간이 지연 시간에 섞이지 않게 먼저 한 번 호출
    except urllib.error.URLError as e:
        sys.exit(f"서버에 연결할 수 없습니다: {e}")

    rows, latencies = [], []
    for q in valid:
        data = search(args.base, q["question"], args.k)
        results = data.get("results", [])
        latencies.append(data.get("elapsedMs", 0))
        gold = norm(q["gold_phrase"])
        same_source = lambda r: r.get("source") == q["source"]
        rows.append({
            "id": q["id"],
            "type": q.get("type", "-"),
            "confusable": bool(q.get("confusable", False)),
            "question": q["question"],
            "subject_rank": first_rank(results, same_source),
            "phrase_rank": first_rank(results, lambda r: same_source(r) and gold in norm(r.get("text"))),
            "top3": [(r.get("source"), r.get("page", r.get("pages")), round(r.get("score") or 0, 3))
                     for r in results[:3]],
        })

    print(f"\n질문 {len(rows)}개  (각 칸: 과목 적중% / 문항 적중%)\n")
    summary = [print_line("전체", rows)]
    for t in sorted({r["type"] for r in rows}):
        summary.append(print_line(f"유형:{t}", [r for r in rows if r["type"] == t]))
    for flag, name in ((True, "헷갈리는 질문"), (False, "일반 질문")):
        part = [r for r in rows if r["confusable"] == flag]
        if part:
            summary.append(print_line(name, part))

    lat = sorted(latencies)
    p95 = lat[int(0.95 * (len(lat) - 1))]
    print(f"\n검색 시간(ms): 중앙값 {statistics.median(lat):.0f}, p95 {p95}, 최대 {lat[-1]}")

    failed = [r for r in rows if r["phrase_rank"] is None or r["phrase_rank"] > 5]
    print(f"\n문항 적중 실패(5위 밖 포함): {len(failed)}개")
    for r in failed:
        print(f"  - id={r['id']} [{r['type']}] {r['question']}")
        print(f"    정답 과목 순위={r['subject_rank']}, 상위3={r['top3']}")

    out = Path(__file__).parent / f"results_{args.label}_{datetime.now():%Y%m%d_%H%M%S}.json"
    out.write_text(json.dumps({
        "label": args.label, "split": args.split, "k": args.k,
        "summary": summary, "latency_ms": lat, "rows": rows,
    }, ensure_ascii=False, indent=2), encoding="utf-8")
    print(f"\n결과 저장: {out}")


if __name__ == "__main__":
    main()