#!/usr/bin/env bash
# measure.sh <subject> <condition> <generator> <seed>
#
# Compile test đã sinh, chạy dưới JaCoCo agent, xuất coverage CSV, rồi đo mutation bằng PIT.
# Dùng cho đường research (SF110). Đường SE113 trên PELA dùng ./gradlew, không dùng script này.
#
#   ./measure.sh pilot c0 randoop 1
#
# Chạy từ research/harness/.
set -euo pipefail

if [ "$#" -ne 4 ]; then
    echo "Dùng: $0 <subject> <condition> <generator> <seed>" >&2
    exit 2
fi

SUBJ=$1
COND=$2
GEN=$3
SEED=$4

TOOLS=${TOOLS:-tools}
SRC="gen/$SUBJ/$COND/$GEN/seed$SEED"
OUT="out/$SUBJ/$COND/$GEN/seed$SEED"

if [ ! -d "$SRC" ]; then
    echo "Không có test đã sinh ở $SRC" >&2
    exit 3
fi

CP=$(cat "subjects/$SUBJ/CLASSPATH")
mkdir -p "$OUT/test-classes"

echo "[1/4] compile test"
javac -nowarn \
    -cp "$CP:$TOOLS/junit-platform-console-standalone.jar:$TOOLS/evosuite-standalone-runtime-1.2.0.jar" \
    -d "$OUT/test-classes" \
    $(find "$SRC" -name '*.java')

echo "[2/4] chạy test dưới JaCoCo agent"
# append=false: không để coverage của seed này lẫn seed trước.
# || true: test sinh tự động fail là bình thường, phép đo coverage vẫn hợp lệ.
java -javaagent:"$TOOLS/jacocoagent.jar"=destfile="$OUT/jacoco.exec",append=false \
    -jar "$TOOLS/junit-platform-console-standalone.jar" execute \
    --class-path "$CP:$OUT/test-classes" \
    --scan-class-path="$OUT/test-classes" \
    --reports-dir="$OUT/junit" \
    --details=summary || true

echo "[3/4] xuất coverage ra CSV"
java -jar "$TOOLS/jacococli.jar" report "$OUT/jacoco.exec" \
    --classfiles "subjects/$SUBJ/classes" \
    --sourcefiles "subjects/$SUBJ/src" \
    --csv "$OUT/coverage.csv" \
    --html "$OUT/coverage-html"

echo "[4/4] mutation score bằng PIT"
java -cp "$CP:$OUT/test-classes:$TOOLS/pitest-entry.jar:$TOOLS/pitest.jar" \
    org.pitest.mutationtest.commandline.MutationCoverageReport \
    --reportDir "$OUT/pit" \
    --targetClasses "$(cat "subjects/$SUBJ/targets.txt")" \
    --targetTests '*' \
    --sourceDirs "subjects/$SUBJ/src" \
    --outputFormats CSV,XML \
    --timestampedReports false || echo "PIT thất bại, xem log; coverage ở trên vẫn dùng được"

echo "Xong: $OUT"
