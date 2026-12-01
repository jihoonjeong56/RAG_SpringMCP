"""질문 후보 검증 + 최종 질문 세트 생성 (표준 라이브러리만 사용)

사용 예:
  python build_questions.py --keep 1,3,4,5      (후보 번호를 골라서 사용)
  python build_questions.py                      (후보 전체 사용)

하는 일:
  1) 정답 문구(gold_phrase)가 실제로 인덱싱된 글에 들어 있는지 서버에서 확인
  2) paraphrase 질문에 정답 문구가 그대로 들어 있지 않은지 확인
  3) 번호를 1부터 다시 매기고, 번호가 3의 배수이면 test, 아니면 dev로 나눔
"""
import argparse
import json
import sys
import unicodedata
import urllib.error
import urllib.parse
import urllib.request
from collections import Counter
from pathlib import Path


def norm(text):
    """유니코드 정규화 후 모든 공백 제거"""
    return "".join(unicodedata.normalize("NFC", text or "").split())


def fetch_chunks(base, source):
    """한 파일의 모든 조각 글을 가져옴 (파일 필터를 쓰면 조각이 20개 이하라 한 번에 다 옴)"""
    params = urllib.parse.urlencode({
        "q": source.replace("-D.pdf", ""),
        "k": 20,
        "source": source,
        "full": "true",
    })
    with urllib.request.urlopen(f"{base}/admin/search?{params}", timeout=180) as resp:
        data = json.loads(resp.read().decode("utf-8"))
    return [norm(r.get("text")) for r in data.get("results", [])]


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--candidates", default="questions_candidates.json")
    ap.add_argument("--out", default="questions.json")
    ap.add_argument("--keep", default="", help="사용할 후보 번호(쉼표로 구분). 비우면 전체")
    ap.add_argument("--base", default="http://localhost:8080")
    ap.add_argument("--force", action="store_true", help="문제가 있어도 저장")
    args = ap.parse_args()

    try:
        sys.stdout.reconfigure(encoding="utf-8")
    except Exception:
        pass

    here = Path(__file__).parent
    candidates = json.loads((here / args.candidates).read_text(encoding="utf-8"))

    if args.keep.strip():
        keep_ids = [int(x) for x in args.keep.split(",") if x.strip()]
        known = {c["id"] for c in candidates}
        unknown = [i for i in keep_ids if i not in known]
        if unknown:
            sys.exit(f"후보에 없는 번호: {unknown}")
        dup = [i for i, n in Counter(keep_ids).items() if n > 1]
        if dup:
            sys.exit(f"중복된 번호: {dup}")
        selected = [c for c in candidates if c["id"] in set(keep_ids)]
    else:
        selected = candidates

    cache = {}
    problems = []
    for c in selected:
        src = c["source"]
        if src not in cache:
            try:
                cache[src] = fetch_chunks(args.base, src)
            except urllib.error.URLError as e:
                sys.exit(f"서버에 연결할 수 없습니다: {e}")
            if not cache[src]:
                print(f"[주의] {src}: 조각이 없습니다. 파일 이름이 DB와 같은지 확인하세요.")

        gold = norm(c["gold_phrase"])
        if not any(gold in chunk for chunk in cache[src]):
            problems.append(f"후보 {c['id']}: 정답 문구를 인덱싱된 글에서 찾을 수 없음 -> {c['gold_phrase']}")
        if c["type"] == "paraphrase" and gold in norm(c["question"]):
            problems.append(f"후보 {c['id']}: paraphrase인데 질문에 정답 문구가 그대로 들어 있음")

    if problems:
        print("확인이 필요한 항목:")
        for p in problems:
            print("  -", p)
        if not args.force:
            sys.exit("\n문제를 고친 뒤 다시 실행하세요. (무시하려면 --force)")

    final = []
    for i, c in enumerate(selected, 1):
        final.append({
            "id": i,
            "split": "test" if i % 3 == 0 else "dev",
            "type": c["type"],
            "confusable": c["confusable"],
            "question": c["question"],
            "source": c["source"],
            "gold_phrase": c["gold_phrase"],
            "candidate_id": c["id"],
        })

    out_path = here / args.out
    out_path.write_text(json.dumps(final, ensure_ascii=False, indent=2), encoding="utf-8")

    print(f"\n질문 {len(final)}개 저장: {out_path}")
    for split in ("dev", "test"):
        part = [q for q in final if q["split"] == split]
        types = Counter(q["type"] for q in part)
        conf = sum(1 for q in part if q["confusable"])
        subjects = len({q["source"] for q in part})
        print(f"  {split:<4} {len(part):>2}개  유형 {dict(types)}  헷갈리는 질문 {conf}개  과목 {subjects}개")


if __name__ == "__main__":
    main()
