#!/usr/bin/env bash
# Đo các bản refactor của LLM theo từng lần chạy: biên dịch, giữ hành vi (test cũ), JaCoCo + PIT.
#
# Dùng (Git Bash, từ gốc repo):  research/harness/measure_refactor.sh C3 "1 2 3" P01 P04 P05
#
# Với mỗi bản: chép research/llm/outputs/<id>_<C>_run<k>.java đè lên lớp gốc, biên dịch, chạy pela_baseline.sh với
# condition "<C>_run<k>", rồi khôi phục lớp gốc (kể cả khi lỗi hoặc bị ngắt giữa chừng).
# Ghi results/behavior.csv và results/metrics.csv; dòng cùng (id, condition) được ghi đè.
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/../.." && pwd)"
COND="$1"; RUNS="$2"; shift 2
BACKEND="$ROOT/backend"
RESULTS="$BACKEND/build/test-results/test"

SRC=""
restore() { [[ -z "$SRC" ]] || git -C "$ROOT" checkout -q -- "$SRC"; SRC=""; }
trap restore EXIT
trap 'exit 130' INT TERM

for ID in "$@"; do
  REL="$(awk -F, -v id="$ID" '$1==id {print $5}' "$ROOT/research/subjects/classes.csv")"
  [[ -n "$REL" ]] || { echo "$ID không có trong classes.csv" >&2; exit 1; }
  [[ -z "$(git -C "$ROOT" status --porcelain -- "$REL")" ]] || { echo "$REL đang có sửa đổi chưa commit, dừng" >&2; exit 1; }
  for K in $RUNS; do
    KEY="${COND}_run$K"
    IN="$ROOT/research/llm/outputs/${ID}_$KEY.java"
    [[ -f "$IN" ]] || { echo "$ID $KEY: chưa có $IN, bỏ qua" >&2; continue; }
    OUT="$ROOT/research/out/$ID/$KEY"; mkdir -p "$OUT"
    SRC="$REL"; cp "$IN" "$ROOT/$REL"
    rm -f "$RESULTS"/TEST-*.xml
    COMPILES=yes
    if ( cd "$BACKEND" && ./gradlew -q compileJava ) > "$OUT/compile.log" 2>&1; then
      "$ROOT/research/harness/pela_baseline.sh" "$KEY" "$ID"
    else
      COMPILES=no; echo "=== $ID $KEY: không biên dịch được, xem $OUT/compile.log"
    fi
    restore
    python -I "$ROOT/research/harness/record_behavior.py" "$ID" "$KEY" "$COMPILES" "$RESULTS"
  done
done
