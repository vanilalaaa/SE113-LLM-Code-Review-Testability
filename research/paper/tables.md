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

## RQ1 — Phát hiện smell, C1, C2, C3 theo từng lần chạy

Nguồn: `research/results/smells.csv`

| Lớp | Điều kiện | Lần | TP | FP | FN | Precision | Recall | OTHER |
|---|---|---|---|---|---|---|---|---|
| P01 LockoutPolicy | C1 | 1 | 0 | 1 | 0 | 0.0% | — | 5 |
| P01 LockoutPolicy | C2 | 1 | 0 | 0 | 0 | — | — | 0 |
| P01 LockoutPolicy | C3 | 1 | 0 | 0 | 0 | — | — | 0 |
| P01 LockoutPolicy | C3 | 2 | 0 | 0 | 0 | — | — | 0 |
| P01 LockoutPolicy | C3 | 3 | 0 | 0 | 0 | — | — | 0 |
| P04 PromptEmbeddingService | C1 | 1 | 1 | 2 | 0 | 33.3% | 100.0% | 3 |
| P04 PromptEmbeddingService | C2 | 1 | 0 | 0 | 1 | — | 0.0% | 0 |
| P04 PromptEmbeddingService | C3 | 1 | 1 | 0 | 0 | 100.0% | 100.0% | 0 |
| P04 PromptEmbeddingService | C3 | 2 | 1 | 0 | 0 | 100.0% | 100.0% | 0 |
| P04 PromptEmbeddingService | C3 | 3 | 1 | 0 | 0 | 100.0% | 100.0% | 0 |
| P05 WritingGradingService | C1 | 1 | 2 | 3 | 0 | 40.0% | 100.0% | 7 |
| P05 WritingGradingService | C2 | 1 | 0 | 0 | 2 | — | 0.0% | 0 |
| P05 WritingGradingService | C3 | 1 | 2 | 0 | 0 | 100.0% | 100.0% | 0 |
| P05 WritingGradingService | C3 | 2 | 2 | 0 | 0 | 100.0% | 100.0% | 0 |
| P05 WritingGradingService | C3 | 3 | 2 | 0 | 0 | 100.0% | 100.0% | 0 |
| Tổng original (micro, 3 lớp) | C1 | 1 | 3 | 6 | 0 | 33.3% | 100.0% | 15 |
| Tổng original (micro, 3 lớp) | C2 | 1 | 0 | 0 | 3 | — | 0.0% | 0 |
| Tổng original (micro, 3 lớp) | C3 | 1 | 3 | 0 | 0 | 100.0% | 100.0% | 0 |
| Tổng original (micro, 3 lớp) | C3 | 2 | 3 | 0 | 0 | 100.0% | 100.0% | 0 |
| Tổng original (micro, 3 lớp) | C3 | 3 | 3 | 0 | 0 | 100.0% | 100.0% | 0 |

## RQ2 — Giữ hành vi và thay đổi độ đo sau refactor

Nguồn: `research/results/behavior.csv + metrics.csv`

| Lớp | Điều kiện | Biên dịch | Pass test cũ | ΔLine | ΔBranch | ΔMutation | Killed/Total |
|---|---|---|---|---|---|---|---|
| P01 LockoutPolicy | C1 | yes | 11/17 | — | — | — | — |
| P01 LockoutPolicy | C2 | yes | 17/17 | +0.0 pp | +0.0 pp | +0.0 pp | 18/18 |
| P01 LockoutPolicy | C3_run1 | yes | 17/17 | +0.0 pp | +0.0 pp | +0.0 pp | 18/18 |
| P01 LockoutPolicy | C3_run2 | yes | 17/17 | +0.0 pp | +0.0 pp | +0.0 pp | 18/18 |
| P01 LockoutPolicy | C3_run3 | yes | 17/17 | +0.0 pp | +0.0 pp | +0.0 pp | 18/18 |
| P04 PromptEmbeddingService | C1 | yes | 7/7 | +1.9 pp | +1.8 pp | -4.5 pp | 21/22 |
| P04 PromptEmbeddingService | C2 | yes | 7/7 | +0.0 pp | +0.0 pp | +0.0 pp | 14/14 |
| P04 PromptEmbeddingService | C3_run1 | yes | 7/7 | +1.1 pp | +1.8 pp | +0.0 pp | 20/20 |
| P04 PromptEmbeddingService | C3_run2 | yes | 7/7 | +0.7 pp | +1.8 pp | +0.0 pp | 19/19 |
| P04 PromptEmbeddingService | C3_run3 | yes | 7/7 | +1.2 pp | +3.2 pp | +0.0 pp | 22/22 |
| P05 WritingGradingService | C1 | yes | 24/24 | -3.2 pp | -8.9 pp | -5.3 pp | 50/56 |
| P05 WritingGradingService | C2 | yes | 24/24 | +0.0 pp | +0.0 pp | +0.0 pp | 52/55 |
| P05 WritingGradingService | C3_run1 | yes | 24/24 | +0.4 pp | +0.0 pp | +1.1 pp | 66/69 |
| P05 WritingGradingService | C3_run2 | yes | 24/24 | +0.3 pp | +0.0 pp | +1.0 pp | 64/67 |
| P05 WritingGradingService | C3_run3 | yes | 24/24 | +0.2 pp | +0.0 pp | +0.6 pp | 59/62 |
