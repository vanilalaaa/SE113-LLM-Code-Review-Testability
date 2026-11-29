# Bảng kết quả (sinh tự động từ research/results — không sửa tay)

## Baseline PELA (condition = original)

Nguồn: `research/results/metrics.csv`

| ID | Lớp | Line | Branch | Mutation | Test strength | Killed/Total |
|---|---|---|---|---|---|---|
| P01 | LockoutPolicy | 100.0% | 100.0% | 100.0% | 100.0% | 18/18 |
| P02 | AccountStanding | 100.0% | 100.0% | 100.0% | 100.0% | 3/3 |
| P03 | DuplicatePromptService | 96.2% | 100.0% | 93.3% | 100.0% | 14/15 |
| P04 | PromptEmbeddingService | 93.6% | 85.7% | 100.0% | 100.0% | 14/14 |
| P05 | WritingGradingService | 96.4% | 100.0% | 94.5% | 100.0% | 52/55 |

## RQ1 — Phát hiện smell, C1 vs C2

Nguồn: `research/results/smells.csv`

| Lớp | Điều kiện | TP | FP | FN | Precision | Recall |
|---|---|---|---|---|---|---|
| P01 LockoutPolicy | C1 | 0 | 1 | 0 | 0.0% | — |
| P01 LockoutPolicy | C2 | 0 | 0 | 0 | — | — |
| P04 PromptEmbeddingService | C1 | 1 | 2 | 0 | 33.3% | 100.0% |
| P04 PromptEmbeddingService | C2 | 0 | 0 | 1 | — | 0.0% |
| P05 WritingGradingService | C1 | 2 | 3 | 0 | 40.0% | 100.0% |
| P05 WritingGradingService | C2 | 0 | 0 | 2 | — | 0.0% |
| Tổng (micro) | C1 | 3 | 6 | 0 | 33.3% | 100.0% |
| Tổng (micro) | C2 | 0 | 0 | 3 | — | 0.0% |

## RQ2 — Giữ hành vi và thay đổi độ đo sau refactor

Nguồn: `research/results/behavior.csv + metrics.csv`

| Lớp | Điều kiện | Biên dịch | Pass test cũ | ΔLine | ΔBranch | ΔMutation |
|---|---|---|---|---|---|---|
| P01 LockoutPolicy | C1 | yes | 11/17 | — | — | — |
| P01 LockoutPolicy | C2 | yes | 17/17 | +0.0 pp | +0.0 pp | +0.0 pp |
| P04 PromptEmbeddingService | C1 | yes | 7/7 | +1.9 pp | +1.8 pp | -4.5 pp |
| P04 PromptEmbeddingService | C2 | yes | 7/7 | +0.0 pp | +0.0 pp | +0.0 pp |
| P05 WritingGradingService | C1 | yes | 24/24 | -3.2 pp | -8.9 pp | -5.3 pp |
| P05 WritingGradingService | C2 | yes | 24/24 | +0.0 pp | +0.0 pp | +0.0 pp |
