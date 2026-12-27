#!/usr/bin/env bash
# Đo baseline (condition = original) cho các lớp PELA: JaCoCo qua Gradle, PIT qua command line.
# Cùng một bộ test cho cả JaCoCo và PIT (RESEARCH_GUIDE mục 5, bước 4).
#
# Dùng (Git Bash, từ gốc repo):  research/harness/pela_baseline.sh [condition] [id...]
#   condition mặc định "original"; id mặc định là mọi dòng trong SUBJECTS bên dưới.
# Cần: JDK 21, jar PIT trong research/harness/tools/ (xem README), không cần Docker
# cho các lớp có unit test.
#
# Đầu ra:
#   research/out/<id>/<condition>/jacoco.csv     dòng JaCoCo của lớp
#   research/out/<id>/<condition>/pit/           báo cáo PIT (mutations.xml, html)
#   research/results/metrics.csv                 1 dòng / (id, condition), ghi đè dòng cũ cùng khoá
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/../.." && pwd)"
TOOLS="$ROOT/research/harness/tools"
BACKEND="$ROOT/backend"
METRICS="$ROOT/research/results/metrics.csv"
COND="${1:-original}"; shift || true

# id | lớp (FQN) | test dùng để đo (cách nhau dấu phẩy)
SUBJECTS=(
  "P01|com.pela.identity.domain.LockoutPolicy|com.pela.identity.domain.LockoutPolicyTest"
  "P02|com.pela.identity.application.usecase.AccountStanding|com.pela.identity.application.usecase.AccountStandingTest,com.pela.identity.application.usecase.AuthServiceTest,com.pela.identity.application.usecase.AccountAccessServiceTest"
  "P03|com.pela.rag.application.usecase.DuplicatePromptService|com.pela.rag.application.usecase.DuplicatePromptServiceTest"
  "P04|com.pela.rag.application.usecase.PromptEmbeddingService|com.pela.rag.application.usecase.PromptEmbeddingServiceTest"
  "P05|com.pela.writing.application.usecase.WritingGradingService|com.pela.writing.application.usecase.WritingGradingServiceTest,com.pela.writing.application.usecase.WritingGradingServiceBranchTest"
)

PIT_VER=1.30.2; PIT_JUNIT5_VER=1.2.3
WTOOLS="$(cygpath -m "$TOOLS")"   # java trên Windows cần đường dẫn kiểu D:/...
PIT_CP="$WTOOLS/pitest-$PIT_VER.jar;$WTOOLS/pitest-entry-$PIT_VER.jar;$WTOOLS/pitest-command-line-$PIT_VER.jar;$WTOOLS/pitest-junit5-plugin-$PIT_JUNIT5_VER.jar;$WTOOLS/commons-text-1.14.0.jar;$WTOOLS/commons-lang3-3.17.0.jar"
for j in pitest-$PIT_VER pitest-entry-$PIT_VER pitest-command-line-$PIT_VER pitest-junit5-plugin-$PIT_JUNIT5_VER; do
  [[ -f "$TOOLS/$j.jar" ]] || { echo "Thiếu $TOOLS/$j.jar" >&2; exit 1; }
done

mkdir -p "$(dirname "$METRICS")"
[[ -f "$METRICS" ]] || echo "id,condition,line_cov,branch_cov,mutation_score,test_strength,killed,total,no_coverage,tests,reason" > "$METRICS"

# Classpath test (đã gồm build/classes main + test) do init script in ra; cũng compile luôn.
CPFILE="$BACKEND/build/test-classpath.txt"
( cd "$BACKEND" && ./gradlew -q -I "$ROOT/research/harness/gradle/print-classpath.init.gradle.kts" printTestClasspath )
TEST_CP="$(cat "$CPFILE")"
CPLIST="$BACKEND/build/test-classpath.lst"; tr ';' '\n' < "$CPFILE" > "$CPLIST"
MOCKITO="$(tr ';' '\n' < "$CPFILE" | grep -m1 'mockito-core-')"

record() { # id cond line branch mut strength killed total nocov tests reason
  local key="$1,$2,"
  grep -v "^$key" "$METRICS" > "$METRICS.tmp" || true
  ( IFS=,; echo "$*" ) >> "$METRICS.tmp"
  { head -1 "$METRICS.tmp"; tail -n +2 "$METRICS.tmp" | sort -t, -k1,1 -k2,2; } > "$METRICS"; rm "$METRICS.tmp"
}

pct() { awk -v a="$1" -v b="$2" 'BEGIN{ if (b==0) print ""; else printf "%.4f", a/b }'; }

for entry in "${SUBJECTS[@]}"; do
  IFS='|' read -r ID CLS TESTS <<< "$entry"
  if [[ $# -gt 0 ]] && [[ ! " $* " =~ " $ID " ]]; then continue; fi
  OUT="$ROOT/research/out/$ID/$COND"; rm -rf "$OUT"; mkdir -p "$OUT"
  echo "=== $ID $CLS ($COND)"

  # 1) JaCoCo: chạy đúng bộ test của lớp, lấy dòng của lớp đó (gộp cả lớp lồng nhau).
  GARGS=(); IFS=',' read -ra TL <<< "$TESTS"; for t in "${TL[@]}"; do GARGS+=(--tests "$t"); done
  if ! ( cd "$BACKEND" && ./gradlew -q test "${GARGS[@]}" jacocoTestReport ) > "$OUT/gradle.log" 2>&1; then
    reason="$(grep -m1 -oE 'Could not find a valid Docker environment|There were failing tests|No tests found' "$OUT/gradle.log" || echo 'gradle test failed')"
    echo "  bỏ qua: $reason"
    record "$ID" "$COND" "" "" "" "" "" "" "" "${TESTS//,/;}" "$reason"
    continue
  fi
  # Test bị skip (vd. @Testcontainers(disabledWithoutDocker = true) khi máy không có Docker) thì
  # Gradle vẫn báo thành công, coverage ra 0%. Ghi là "chưa đo", không ghi số 0.
  RAN=0
  for t in "${TL[@]}"; do
    x="$BACKEND/build/test-results/test/TEST-$t.xml"
    [[ -f "$x" ]] && RAN=$((RAN + $(grep -m1 -o '<testsuite[^>]*' "$x" | awk '{match($0,/tests="[0-9]+"/); a=substr($0,RSTART+7,RLENGTH-8); match($0,/skipped="[0-9]+"/); b=substr($0,RSTART+9,RLENGTH-10); print a-b}')))
  done
  if [[ $RAN -eq 0 ]]; then
    echo "  bỏ qua: không test nào chạy (bị skip, có thể do thiếu Docker)"
    record "$ID" "$COND" "" "" "" "" "" "" "" "${TESTS//,/;}" "0 tests ran (skipped; Docker unavailable?)"
    continue
  fi
  PKG="${CLS%.*}"; SIMPLE="${CLS##*.}"
  awk -F, -v p="$PKG" -v c="$SIMPLE" '$2==p && ($3==c || index($3, c".")==1)' \
    "$BACKEND/build/reports/jacoco/test/jacocoTestReport.csv" > "$OUT/jacoco.csv"
  # Cột JaCoCo CSV: 6/7 branch missed/covered, 8/9 line missed/covered
  read -r BM BC LM LC < <(awk -F, '{bm+=$6; bc+=$7; lm+=$8; lc+=$9} END{print bm+0, bc+0, lm+0, lc+0}' "$OUT/jacoco.csv")
  LINE="$(pct "$LC" $((LM+LC)))"; BRANCH="$(pct "$BC" $((BM+BC)))"

  # 2) PIT: cùng bộ test, mutator mặc định (DEFAULTS), 1 luồng để kết quả ổn định.
  # Classpath quá dài cho dòng lệnh Windows: PIT đọc từ file (1 mục / dòng).
  if ! java -cp "$PIT_CP" org.pitest.mutationtest.commandline.MutationCoverageReport \
      --reportDir "$(cygpath -w "$OUT/pit")" \
      --targetClasses "$CLS,$CLS\$*" \
      --targetTests "$TESTS" \
      --sourceDirs "$(cygpath -w "$BACKEND/src/main/java")" \
      --classPathFile "$(cygpath -w "$CPLIST")" \
      --outputFormats XML,HTML \
      --timestampedReports=false \
      --threads 1 \
      --jvmArgs "-javaagent:$MOCKITO,-Xmx768m" \
      > "$OUT/pit.log" 2>&1; then
    echo "  PIT lỗi, xem $OUT/pit.log"
    record "$ID" "$COND" "$LINE" "$BRANCH" "" "" "" "" "" "${TESTS//,/;}" "pit failed"
    continue
  fi
  # mutations.xml: thuộc tính status = KILLED, SURVIVED, NO_COVERAGE, TIMED_OUT, MEMORY_ERROR, RUN_ERROR.
  # Đếm như PIT: KILLED + TIMED_OUT + MEMORY_ERROR là "detected". (Báo cáo CSV của PIT cần thêm commons-text.)
  read -r KILLED TOTAL NOCOV < <(grep -o "status='[A-Z_]*'" "$OUT/pit/mutations.xml" | awk -F"'" '{t++; if ($2=="KILLED"||$2=="TIMED_OUT"||$2=="MEMORY_ERROR") k++; if ($2=="NO_COVERAGE") n++} END{print k+0, t+0, n+0}')
  MUT="$(pct "$KILLED" "$TOTAL")"; STRENGTH="$(pct "$KILLED" $((TOTAL-NOCOV)))"
  record "$ID" "$COND" "$LINE" "$BRANCH" "$MUT" "$STRENGTH" "$KILLED" "$TOTAL" "$NOCOV" "${TESTS//,/;}" ""
  echo "  line=$LINE branch=$BRANCH mutation=$MUT strength=$STRENGTH ($KILLED/$TOTAL, no_cov=$NOCOV)"
done
