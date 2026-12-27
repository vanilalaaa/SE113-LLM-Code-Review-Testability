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
| P01 LockoutPolicy | C1 | 2 | 0 | 1 | 0 | 0.0% | — | 5 |
| P01 LockoutPolicy | C1 | 3 | 0 | 1 | 0 | 0.0% | — | 5 |
| P01 LockoutPolicy | C2 | 1 | 0 | 0 | 0 | — | — | 0 |
| P01 LockoutPolicy | C2 | 2 | 0 | 0 | 0 | — | — | 0 |
| P01 LockoutPolicy | C2 | 3 | 0 | 0 | 0 | — | — | 0 |
| P01 LockoutPolicy | C3 | 1 | 0 | 0 | 0 | — | — | 0 |
| P01 LockoutPolicy | C3 | 2 | 0 | 0 | 0 | — | — | 0 |
| P01 LockoutPolicy | C3 | 3 | 0 | 0 | 0 | — | — | 0 |
| P04 PromptEmbeddingService | C1 | 1 | 1 | 2 | 0 | 33.3% | 100.0% | 3 |
| P04 PromptEmbeddingService | C1 | 2 | 1 | 1 | 0 | 50.0% | 100.0% | 2 |
| P04 PromptEmbeddingService | C1 | 3 | 1 | 1 | 0 | 50.0% | 100.0% | 3 |
| P04 PromptEmbeddingService | C2 | 1 | 0 | 0 | 1 | — | 0.0% | 0 |
| P04 PromptEmbeddingService | C2 | 2 | 0 | 0 | 1 | — | 0.0% | 0 |
| P04 PromptEmbeddingService | C2 | 3 | 0 | 0 | 1 | — | 0.0% | 0 |
| P04 PromptEmbeddingService | C3 | 1 | 1 | 0 | 0 | 100.0% | 100.0% | 0 |
| P04 PromptEmbeddingService | C3 | 2 | 1 | 0 | 0 | 100.0% | 100.0% | 0 |
| P04 PromptEmbeddingService | C3 | 3 | 1 | 0 | 0 | 100.0% | 100.0% | 0 |
| P05 WritingGradingService | C1 | 1 | 2 | 3 | 0 | 40.0% | 100.0% | 7 |
| P05 WritingGradingService | C1 | 2 | 1 | 3 | 1 | 25.0% | 50.0% | 4 |
| P05 WritingGradingService | C1 | 3 | 2 | 3 | 0 | 40.0% | 100.0% | 2 |
| P05 WritingGradingService | C2 | 1 | 0 | 0 | 2 | — | 0.0% | 0 |
| P05 WritingGradingService | C2 | 2 | 0 | 0 | 2 | — | 0.0% | 0 |
| P05 WritingGradingService | C2 | 3 | 0 | 0 | 2 | — | 0.0% | 0 |
| P05 WritingGradingService | C3 | 1 | 2 | 0 | 0 | 100.0% | 100.0% | 0 |
| P05 WritingGradingService | C3 | 2 | 2 | 0 | 0 | 100.0% | 100.0% | 0 |
| P05 WritingGradingService | C3 | 3 | 2 | 0 | 0 | 100.0% | 100.0% | 0 |
| P01s P01s | C1 | 1 | 4 | 0 | 0 | 100.0% | 100.0% | 3 |
| P01s P01s | C1 | 2 | 4 | 0 | 0 | 100.0% | 100.0% | 4 |
| P01s P01s | C1 | 3 | 4 | 0 | 0 | 100.0% | 100.0% | 3 |
| P01s P01s | C2 | 1 | 4 | 0 | 0 | 100.0% | 100.0% | 0 |
| P01s P01s | C2 | 2 | 4 | 0 | 0 | 100.0% | 100.0% | 0 |
| P01s P01s | C2 | 3 | 4 | 0 | 0 | 100.0% | 100.0% | 0 |
| P01s P01s | C3 | 1 | 4 | 0 | 0 | 100.0% | 100.0% | 0 |
| P01s P01s | C3 | 2 | 4 | 0 | 0 | 100.0% | 100.0% | 0 |
| P01s P01s | C3 | 3 | 4 | 0 | 0 | 100.0% | 100.0% | 0 |
| P04s P04s | C1 | 1 | 4 | 0 | 1 | 100.0% | 80.0% | 6 |
| P04s P04s | C1 | 2 | 4 | 0 | 1 | 100.0% | 80.0% | 4 |
| P04s P04s | C1 | 3 | 3 | 0 | 2 | 100.0% | 60.0% | 7 |
| P04s P04s | C2 | 1 | 2 | 2 | 3 | 50.0% | 40.0% | 0 |
| P04s P04s | C2 | 3 | 1 | 4 | 4 | 20.0% | 20.0% | 0 |
| P04s P04s | C3 | 1 | 5 | 0 | 0 | 100.0% | 100.0% | 0 |
| P04s P04s | C3 | 2 | 5 | 0 | 0 | 100.0% | 100.0% | 0 |
| P04s P04s | C3 | 3 | 5 | 0 | 0 | 100.0% | 100.0% | 0 |
| P05s P05s | C1 | 1 | 6 | 2 | 0 | 75.0% | 100.0% | 3 |
| P05s P05s | C1 | 2 | 5 | 1 | 1 | 83.3% | 83.3% | 4 |
| P05s P05s | C1 | 3 | 5 | 3 | 1 | 62.5% | 83.3% | 3 |
| P05s P05s | C2 | 1 | 0 | 4 | 6 | 0.0% | 0.0% | 0 |
| P05s P05s | C2 | 2 | 0 | 4 | 6 | 0.0% | 0.0% | 0 |
| P05s P05s | C2 | 3 | 1 | 3 | 5 | 25.0% | 16.7% | 0 |
| P05s P05s | C3 | 1 | 6 | 0 | 0 | 100.0% | 100.0% | 0 |
| P05s P05s | C3 | 2 | 5 | 0 | 1 | 100.0% | 83.3% | 0 |
| P05s P05s | C3 | 3 | 5 | 0 | 1 | 100.0% | 83.3% | 0 |
| Tổng original (micro, 3 lớp) | C1 | 1 | 3 | 6 | 0 | 33.3% | 100.0% | 15 |
| Tổng original (micro, 3 lớp) | C1 | 2 | 2 | 5 | 1 | 28.6% | 66.7% | 11 |
| Tổng original (micro, 3 lớp) | C1 | 3 | 3 | 5 | 0 | 37.5% | 100.0% | 10 |
| Tổng original (micro, 3 lớp) | C2 | 1 | 0 | 0 | 3 | — | 0.0% | 0 |
| Tổng original (micro, 3 lớp) | C2 | 2 | 0 | 0 | 3 | — | 0.0% | 0 |
| Tổng original (micro, 3 lớp) | C2 | 3 | 0 | 0 | 3 | — | 0.0% | 0 |
| Tổng original (micro, 3 lớp) | C3 | 1 | 3 | 0 | 0 | 100.0% | 100.0% | 0 |
| Tổng original (micro, 3 lớp) | C3 | 2 | 3 | 0 | 0 | 100.0% | 100.0% | 0 |
| Tổng original (micro, 3 lớp) | C3 | 3 | 3 | 0 | 0 | 100.0% | 100.0% | 0 |
| Tổng seeded (micro, 3 lớp) | C1 | 1 | 14 | 2 | 1 | 87.5% | 93.3% | 12 |
| Tổng seeded (micro, 3 lớp) | C1 | 2 | 13 | 1 | 2 | 92.9% | 86.7% | 12 |
| Tổng seeded (micro, 3 lớp) | C1 | 3 | 12 | 3 | 3 | 80.0% | 80.0% | 13 |
| Tổng seeded (micro, 3 lớp) | C2 | 1 | 6 | 6 | 9 | 50.0% | 40.0% | 0 |
| Tổng seeded (micro, 2 lớp) | C2 | 2 | 4 | 4 | 6 | 50.0% | 40.0% | 0 |
| Tổng seeded (micro, 3 lớp) | C2 | 3 | 6 | 7 | 9 | 46.2% | 40.0% | 0 |
| Tổng seeded (micro, 3 lớp) | C3 | 1 | 15 | 0 | 0 | 100.0% | 100.0% | 0 |
| Tổng seeded (micro, 3 lớp) | C3 | 2 | 14 | 0 | 1 | 100.0% | 93.3% | 0 |
| Tổng seeded (micro, 3 lớp) | C3 | 3 | 14 | 0 | 1 | 100.0% | 93.3% | 0 |

## RQ1 — Recall trên lớp cấy smell

Nguồn: `research/results/smells_recall.csv`

| Điều kiện | Lần | Cấy: Controllability | Cấy: Observability | Cấy: tổng | Tự nhiên: CPX-1 | Cấy: đúng mã, bỏ qua dòng |
|---|---|---|---|---|---|---|
| C1 | 1 | 5/6 (83.3%) | 6/6 (100.0%) | 11/12 (91.7%) | 3/3 (100.0%) | — |
| C1 | 2 | 5/6 (83.3%) | 6/6 (100.0%) | 11/12 (91.7%) | 2/3 (66.7%) | — |
| C1 | 3 | 5/6 (83.3%) | 6/6 (100.0%) | 11/12 (91.7%) | 1/3 (33.3%) | — |
| C1 | gộp | 15/18 (83.3%) | 18/18 (100.0%) | 33/36 (91.7%) | 6/9 (66.7%) | — |
| C2 | 1 | 3/6 (50.0%) | 3/6 (50.0%) | 6/12 (50.0%) | 0/3 (0.0%) | 12/12 (100.0%) |
| C2 | 2 | 2/4 (50.0%) | 2/4 (50.0%) | 4/8 (50.0%) | 0/2 (0.0%) | 8/8 (100.0%) |
| C2 | 3 | 2/6 (33.3%) | 4/6 (66.7%) | 6/12 (50.0%) | 0/3 (0.0%) | 12/12 (100.0%) |
| C2 | gộp | 7/16 (43.8%) | 9/16 (56.2%) | 16/32 (50.0%) | 0/8 (0.0%) | 32/32 (100.0%) |
| C3 | 1 | 6/6 (100.0%) | 6/6 (100.0%) | 12/12 (100.0%) | 3/3 (100.0%) | 12/12 (100.0%) |
| C3 | 2 | 6/6 (100.0%) | 6/6 (100.0%) | 12/12 (100.0%) | 2/3 (66.7%) | 12/12 (100.0%) |
| C3 | 3 | 6/6 (100.0%) | 6/6 (100.0%) | 12/12 (100.0%) | 2/3 (66.7%) | 12/12 (100.0%) |
| C3 | gộp | 18/18 (100.0%) | 18/18 (100.0%) | 36/36 (100.0%) | 7/9 (77.8%) | 36/36 (100.0%) |

## RQ1 — Độ ổn định giữa các lần chạy

Nguồn: `research/results/smells_stability.csv`

| Lớp | Điều kiện | Số lần chấm được | Finding mỗi lần | Giống hệt | Jaccard TB |
|---|---|---|---|---|---|
| P01 | C1 | 3 | 1 / 1 / 1 | yes | 1.00 |
| P01 | C2 | 3 | 0 / 0 / 0 | yes | 1.00 |
| P01 | C3 | 3 | 0 / 0 / 0 | yes | 1.00 |
| P04 | C1 | 3 | 3 / 2 / 2 | no | 0.78 |
| P04 | C2 | 3 | 0 / 0 / 0 | yes | 1.00 |
| P04 | C3 | 3 | 1 / 1 / 1 | yes | 1.00 |
| P05 | C1 | 3 | 5 / 4 / 5 | no | 0.87 |
| P05 | C2 | 3 | 0 / 0 / 0 | yes | 1.00 |
| P05 | C3 | 3 | 2 / 2 / 2 | yes | 1.00 |
| P01s | C1 | 3 | 4 / 4 / 4 | yes | 1.00 |
| P01s | C2 | 3 | 4 / 4 / 4 | yes | 1.00 |
| P01s | C3 | 3 | 4 / 4 / 4 | yes | 1.00 |
| P04s | C1 | 3 | 4 / 4 / 3 | no | 0.83 |
| P04s | C2 | 2 | 4 / 5 | no | 0.80 |
| P04s | C3 | 3 | 5 / 5 / 5 | yes | 1.00 |
| P05s | C1 | 3 | 8 / 6 / 8 | no | 0.76 |
| P05s | C2 | 3 | 4 / 4 / 4 | no | 0.25 |
| P05s | C3 | 3 | 6 / 5 / 5 | no | 0.89 |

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
