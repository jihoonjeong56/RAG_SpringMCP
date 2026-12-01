"""과목별 조각 글을 파일로 저장 (질문 작성 참고용, 표준 라이브러리만 사용)"""
import json
import sys
import urllib.error
import urllib.parse
import urllib.request
from pathlib import Path

BASE = "http://localhost:8080"
SUBJECTS = [
        "공중보건-D.pdf",
    "보건행정-D.pdf",
    "지역사회간호-D.pdf",
    "간호관리-D.pdf",
    "정보보호론-D.pdf",
    "컴퓨터일반-D.pdf",
    "행정법총론-D.pdf",
    "행정학개론(지방행정 포함)-D.pdf",
    "재난관리론-D.pdf",
    "안전관리론-D.pdf",
    "환경공학개론-D.pdf",
]

def fetch(source):
    params = urllib.parse.urlencode({
        "q": source.replace("-D.pdf", ""),
        "k": 20,
        "source": source,
        "full": "true"
    })
    with urllib.request.urlopen(f"{BASE}/admin/search?{params}", timeout=180) as resp:
        return json.loads(resp.read().decode("utf-8"))["results"]

def sort_key(item):
    text = item.get("text") or ""
    page = item.get("page", item.get("pages")) or 0
    # 같은 쪽에 조각이 둘이면 머리글("책형")이 있는 앞 조각을 먼저
    return (page, 0 if "책형" in text[:80] else 1)

def main():
    try:
        sys.stdout.reconfigure(encoding="utf-8")
    except Exception:
        pass

    out_dir = Path(__file__).parent / "subjects"
    out_dir.mkdir(exist_ok=True)

    for source in SUBJECTS:
        try:
            results = fetch(source)
        except urllib.error.URLError as e:
            sys.exit(f"서버에 연결할 수 없습니다.: {e}")

        if not results:
            print(f"[비어있음] {source} (파일 이름이 DB와 같은지 확인)")
            continue

        results.sort(key=sort_key)
        lines = []
        for r in results:
            text = r.get("text") or ""
            page = r.get("page", r.get("pages"))
            lines.append(f"===== {source} / {page}쪽 / {len(text)}자 ======")
            lines.append(text)
            lines.append("")
            
        name = source.replace(".pdf", "") + ".txt"
        (out_dir / name).write_text("\n".join(lines), encoding="utf-8")
        print(f"{source}: 조각 {len(results)}개 저장")

    print(f"\n저장 위치: {out_dir}")


if __name__ == "__main__":
    main()