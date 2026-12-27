"""Run the C1 / C2 / C3 LLM review conditions on the subject classes (guide step 2, owner: Thinh).

Conventions follow RESEARCH_GUIDE_LLM_Testability.md (sections 4, 5, 7).

C1 = generic review prompt (prompts/prompt_c1.txt), free-text answer.
C2 = testability-rubric prompt (prompts/prompt_c2.txt), JSON answer that must match schemas/output_schema.json.
C3 = C2 with a refined CPX-1 rule (long OR branchy, no "mixes infrastructure" clause) and line-numbered source
     (prompts/prompt_c3.txt), same JSON schema. Final task plan, 2026-12.
The class source is appended to the prompt as "### CLASS UNDER REVIEW\\n<code>".

Input: research/subjects/classes.csv. Required columns: id and the source path, named either path (current
team file: id,class,fqn,path,loc,test_classes) or file_path (guide section 4). The path is relative to --root
(default: the current folder, run from the repository root).

Output in research/llm/outputs/ (one run per class and condition, as in the guide):
  <id>_<C>.json   metadata (model, time, prompt/source hash), raw answer, parsed answer, validation errors
  <id>_<C>.java   refactored code (input for the behaviour check, step 3)
C1 answers are stored verbatim; the list of changes is extracted by hand (guide step 2).

Usage (from the repository root):
  python research/llm/run_llm_review.py --dry-run     # build and save prompts only, no API call
  python research/llm/run_llm_review.py               # real run, needs GEMINI_API_KEY and google-genai
  python research/llm/run_llm_review.py --conditions C3 --only P01 P04 P05 --repeat 3
        # C3, runs 1-3 -> <id>_C3_run1..3.*
  python research/llm/run_llm_review.py --conditions C1 C2 --only P01 P04 P05 --repeat 2 --first-run 2
        # two more runs of C1/C2 -> <id>_<C>_run2..3.*; the v1 files <id>_<C>.* count as run 1

Line numbers (--number-lines): auto (default) numbers the source for C3 only, so C1/C2 get the same input as v1;
on / off force it for every condition. A numbered line looks like "  42| code".

The API key is read from the GEMINI_API_KEY environment variable and is never printed or stored.
"""
import argparse
import csv
import hashlib
import json
import os
import re
import sys
import time
from datetime import datetime, timezone
from pathlib import Path

HERE = Path(__file__).resolve().parent
CONDITIONS = ("C1", "C2", "C3")
JSON_CONDITIONS = ("C2", "C3")  # rubric prompts with a JSON answer
NUMBERED_BY_DEFAULT = ("C3",)


def read(path: Path) -> str:
    return path.read_text(encoding="utf-8")


def sha256(text: str) -> str:
    return hashlib.sha256(text.encode("utf-8")).hexdigest()


def number_lines(source: str) -> str:
    """Prefix every line with its 1-based number, e.g. '  42| code'. The width fits the longest number."""
    lines = source.splitlines()
    width = max(4, len(str(len(lines))))
    return "\n".join(f"{i:>{width}}| {line}" for i, line in enumerate(lines, 1)) + "\n"


def strip_line_numbers(code: str) -> str:
    """Remove '  42| ' prefixes if the model copied them into the refactored code (all lines must have one)."""
    lines = code.splitlines()
    pat = re.compile(r"^\s*\d+\| ?")
    if lines and all(pat.match(l) or not l.strip() for l in lines):
        return "\n".join(pat.sub("", l, count=1) for l in lines)
    return code


def use_numbers(condition: str, mode: str) -> bool:
    return mode == "on" or (mode == "auto" and condition in NUMBERED_BY_DEFAULT)


def build_prompt(condition: str, source: str, schema_text: str, numbered: bool = False) -> str:
    instructions = read(HERE / "prompts" / f"prompt_{condition.lower()}.txt").strip()
    parts = [instructions]
    if numbered:
        source = number_lines(source)
    if condition in JSON_CONDITIONS:
        parts.append("JSON schema of the answer:\n" + schema_text.strip())
    parts.append("### CLASS UNDER REVIEW\n" + source)
    return "\n\n".join(parts)


def extract_java(text: str) -> str | None:
    """First fenced code block of a free-text (C1) answer."""
    m = re.search(r"```(?:java)?\s*\n(.*?)```", text, re.S)
    return m.group(1).strip() if m else None


def validate_json_answer(raw: str, schema: dict) -> tuple[dict | None, list[str]]:
    """Parse a C2/C3 answer and check required fields, types and allowed smell codes of output_schema.json."""
    errors: list[str] = []
    try:
        data = json.loads(raw)
    except json.JSONDecodeError as e:
        return None, [f"INVALID_JSON: {e.msg} at {e.pos}"]
    if not isinstance(data, dict):
        return None, ["INVALID_JSON: top level is not an object"]
    for key in schema.get("required", []):
        if key not in data:
            errors.append(f"MISSING_FIELD: {key}")
    for key in ("class_name", "refactored_code"):
        if key in data and not isinstance(data[key], str):
            errors.append(f"TYPE: {key} is not a string")
    findings = data.get("findings", [])
    if not isinstance(findings, list):
        errors.append("TYPE: findings is not an array")
        findings = []
    item = schema["properties"]["findings"]["items"]
    allowed = {k: set(v["enum"]) for k, v in item["properties"].items() if "enum" in v}
    for i, f in enumerate(findings):
        if not isinstance(f, dict):
            errors.append(f"TYPE: findings[{i}] is not an object")
            continue
        for key in item.get("required", []):
            if key not in f:
                errors.append(f"MISSING_FIELD: findings[{i}].{key}")
        for key, values in allowed.items():
            if key in f and f[key] not in values:
                errors.append(f"ENUM: findings[{i}].{key}={f[key]!r}")
        if "line" in f and not isinstance(f["line"], int):
            errors.append(f"TYPE: findings[{i}].line is not an integer")
    return data, errors


def call_gemini(client, model: str, prompt: str, condition: str, temperature: float, timeout_s: int):
    from google.genai import types  # imported lazily so --dry-run needs no SDK

    config = types.GenerateContentConfig(
        temperature=temperature,
        response_mime_type="application/json" if condition in JSON_CONDITIONS else "text/plain",
        http_options=types.HttpOptions(timeout=timeout_s * 1000),
    )
    response = client.models.generate_content(model=model, contents=prompt, config=config)
    usage = getattr(response, "usage_metadata", None)
    tokens = {
        "prompt": getattr(usage, "prompt_token_count", None),
        "output": getattr(usage, "candidates_token_count", None),
    } if usage else None
    return response.text or "", tokens


TRANSIENT = ("503", "UNAVAILABLE", "429", "RESOURCE_EXHAUSTED", "500", "INTERNAL", "Timeout", "timed out")


def is_transient(e: Exception) -> bool:
    """Overload, rate limit, server error or timeout: worth trying again. Auth or bad request errors are not."""
    text = f"{type(e).__name__}: {e}"
    return any(t in text for t in TRANSIENT)


def call_with_retry(client, args, prompt: str, cond: str, attempts_log: list):
    """Call Gemini; on a transient error wait backoff * attempt seconds and try again, up to --retries times."""
    for attempt in range(1, args.retries + 2):
        try:
            result = call_gemini(client, args.model, prompt, cond, args.temperature, args.timeout)
            attempts_log.append({"attempt": attempt, "result": "ok"})
            return result
        except Exception as e:
            msg = f"{type(e).__name__}: {str(e)[:300]}"
            attempts_log.append({"attempt": attempt, "result": msg})
            if attempt > args.retries or not is_transient(e):
                raise
            wait = args.backoff * attempt
            print(f"    transient error (attempt {attempt}), retry in {wait:.0f}s: {msg[:90]}")
            time.sleep(wait)


def load_classes(path: Path) -> list[dict]:
    if not path.is_file():
        sys.exit(f"Class list not found: {path}")
    with path.open(encoding="utf-8-sig", newline="") as f:
        rows = list(csv.DictReader(f))
    # The team file uses "path"; the guide (section 4) names it "file_path". Accept both.
    for row in rows:
        if "file_path" not in row and "path" in row:
            row["file_path"] = row["path"]
    missing = {"id", "file_path"} - set(rows[0].keys() if rows else [])
    if missing:
        sys.exit(f"{path}: missing column(s) {sorted(missing)} (need id and file_path or path)")
    return rows


def main() -> None:
    p = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    p.add_argument("--classes", type=Path, default=HERE.parent / "subjects" / "classes.csv")
    p.add_argument("--root", type=Path, default=Path("."), help="base folder of file_path (default: cwd)")
    p.add_argument("--out", type=Path, default=HERE / "outputs")
    p.add_argument("--model", default="gemini-3.8-flash")
    p.add_argument("--conditions", nargs="+", choices=CONDITIONS, default=list(CONDITIONS))
    p.add_argument("--only", nargs="+", help="run only these class ids")
    p.add_argument("--repeat", "--runs", dest="runs", type=int, default=1,
                   help="repetitions per class and condition (v1 paper: 1; final task: 3)")
    p.add_argument("--first-run", type=int, default=1,
                   help="number of the first run; use 2 to add runs to v1 files (<id>_<C>.* = run 1)")
    p.add_argument("--number-lines", choices=("auto", "on", "off"), default="auto",
                   help="prefix source lines with numbers: auto = C3 only (default), on = all, off = none")
    p.add_argument("--temperature", type=float, default=0.0)
    p.add_argument("--timeout", type=int, default=120, help="seconds per API call")
    p.add_argument("--pause", type=float, default=2.0, help="seconds between API calls (rate limit)")
    p.add_argument("--retries", type=int, default=4, help="extra attempts on 503/429/5xx/timeout")
    p.add_argument("--backoff", type=float, default=20.0, help="seconds; wait = backoff * attempt number")
    p.add_argument("--force", action="store_true",
                   help="re-run classes that already have an answer (status OK or INVALID_OUTPUT)")
    p.add_argument("--dry-run", action="store_true", help="save prompts only, do not call the API")
    args = p.parse_args()

    schema_text = read(HERE / "schemas" / "output_schema.json")
    schema = json.loads(schema_text)
    classes = load_classes(args.classes)
    if args.only:
        classes = [r for r in classes if r["id"] in set(args.only)]

    client = None
    if not args.dry_run:
        if not os.environ.get("GEMINI_API_KEY"):
            sys.exit("GEMINI_API_KEY is not set in the environment.")
        from google import genai

        client = genai.Client(api_key=os.environ["GEMINI_API_KEY"])

    args.out.mkdir(parents=True, exist_ok=True)
    summary = []
    for row in classes:
        src_path = (args.root / row["file_path"]).resolve()
        if not src_path.is_file():
            print(f"[skip] {row['id']}: file not found {row['file_path']}")
            summary.append({"id": row["id"], "status": "SOURCE_NOT_FOUND"})
            continue
        source = read(src_path)
        for cond in args.conditions:
            numbered = use_numbers(cond, args.number_lines)
            prompt = build_prompt(cond, source, schema_text, numbered)
            for k in range(args.first_run, args.first_run + args.runs):
                # v1 names (<id>_<C>.*) only for a single C1/C2 run; C3 and repeats are always <id>_<C>_run<k>.*
                single = args.runs == 1 and args.first_run == 1 and cond in ("C1", "C2")
                stem = f"{row['id']}_{cond}" if single else f"{row['id']}_{cond}_run{k}"
                previous = args.out / f"{stem}.json"
                if not args.dry_run and not args.force and previous.is_file():
                    old = json.loads(previous.read_text(encoding="utf-8")).get("status")
                    if old in ("OK", "INVALID_OUTPUT"):  # an answer exists; invalid answers are not re-asked
                        print(f"[keep {old}] {stem}")
                        summary.append({"id": row["id"], "condition": cond, "run": k, "status": old})
                        continue
                meta = {
                    "id": row["id"],
                    "condition": cond,
                    "run": k,
                    "model": args.model,
                    "temperature": args.temperature,
                    "numbered_lines": numbered,
                    "file_path": row["file_path"],
                    "source_sha256": sha256(source),
                    "prompt_sha256": sha256(prompt),
                    "csv_row": row,
                    "started_at": datetime.now(timezone.utc).isoformat(),
                }
                record = {"meta": meta}
                if args.dry_run:
                    (args.out / f"{stem}.prompt.txt").write_text(prompt, encoding="utf-8")
                    record["status"] = "DRY_RUN"
                else:
                    t0 = time.monotonic()
                    meta["attempts"] = []
                    try:
                        raw, tokens = call_with_retry(client, args, prompt, cond, meta["attempts"])
                        meta["tokens"] = tokens
                        record["raw"] = raw
                        if cond in JSON_CONDITIONS:
                            parsed, errors = validate_json_answer(raw, schema)
                            code = parsed.get("refactored_code") if parsed else None
                            if code and numbered:
                                code = strip_line_numbers(code)
                        else:
                            parsed, errors = None, []
                            code = extract_java(raw)
                            if code is None:
                                errors.append("NO_JAVA_BLOCK")
                        record["parsed"] = parsed
                        record["errors"] = errors
                        record["status"] = "OK" if not errors else "INVALID_OUTPUT"
                        if code:
                            (args.out / f"{stem}.java").write_text(code, encoding="utf-8")
                    except Exception as e:  # API errors are recorded, the batch goes on
                        record["status"] = "API_ERROR"
                        record["errors"] = [f"{type(e).__name__}: {str(e)[:300]}"]
                    meta["latency_s"] = round(time.monotonic() - t0, 2)
                    time.sleep(args.pause)
                (args.out / f"{stem}.json").write_text(json.dumps(record, ensure_ascii=False, indent=2), encoding="utf-8")
                summary.append({"id": row["id"], "condition": cond, "run": k, "status": record["status"]})
                print(f"[{record['status']}] {stem}")

    # summary.json keeps the entries of earlier batches; an entry of this batch replaces the same id/condition/run.
    summary_path = args.out / ("summary_dry_run.json" if args.dry_run else "summary.json")
    merged = {}
    if summary_path.is_file():
        for e in json.loads(summary_path.read_text(encoding="utf-8")):
            merged[(e.get("id"), e.get("condition"), e.get("run"))] = e
    for e in summary:
        merged[(e.get("id"), e.get("condition"), e.get("run"))] = e
    summary_path.write_text(json.dumps(list(merged.values()), indent=2), encoding="utf-8")


if __name__ == "__main__":
    main()
