# Nhật ký thí nghiệm

Mỗi lần chạy research ghi một entry, **ghi lúc chạy, không ghi sau**. Nhật ký này là nền của
replication package mà ICST yêu cầu: không có nó thì sau 6 tuần không ai lần lại được con số nào
sinh ra từ bản code nào.

Bắt buộc mỗi entry: ngày giờ, model + version chính xác, prompt dùng bản nào, seed, version công cụ,
git sha của code đầu vào, đường dẫn kết quả, và bất thường gặp phải.

---

## Mẫu

```markdown
## 2026-11-06 14:20 — pilot C0 vs C2, Randoop
- Subject: 25 class, danh sách subjects/pilot/classlist.txt (git sha abc1234)
- Code C2: research/llm/out/2026-11-05/ (git sha def5678)
- LLM: gemini-<tên model đầy đủ>, temperature 0, 3 lần/class
- Prompt: research/llm/prompts/c2-rubric.md (git sha def5678)
- Generator: Randoop 4.3.4, --time-limit=60, seed 1/2/3
- JDK: 11.0.25-tem
- JaCoCo: 0.8.13 (agent + cli) · PIT: <ver>
- Máy: 8 core, chạy tuần tự 1 luồng
- Kết quả: out/pilot/summary.csv
- Bất thường: 2 class C2 không compile (ghi trong CSV, cột reason)
```

---

## 2026-11-04 — dựng khung harness

- Chưa chạy thí nghiệm nào. Mới tạo cây thư mục, `measure.sh` và file này.
- Chưa tải công cụ về `tools/`: Randoop, EvoSuite, JaCoCo CLI, PIT, junit-platform-console.
- Chưa có subject nào trong `subjects/` — chờ danh sách class SF110 từ Uyên.
- `measure.sh` **chưa chạy thử lần nào**: xem mục "Chưa kiểm chứng" trong README của repo.
