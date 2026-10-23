# Lab1 — Test Cases mẫu (Blackbox: Equivalence Partitioning + BVA)

Đối tượng: chức năng kiểm tra ngày của mini app (nhập Day/Month/Year → VALID/INVALID).
Kỹ thuật: Phân vùng tương đương (EP) + Phân tích giá trị biên (BVA). *(Lab1 — Uyên)*

## A. Kiểm tra validation input
| TC | Mục tiêu | Day | Month | Year | Kết quả mong đợi |
|----|----------|-----|-------|------|------------------|
| TC-V01 | Bỏ trống ngày | (trống) | 6 | 2023 | Lỗi: "Day is required" |
| TC-V02 | Ký tự không phải số | 1a | 6 | 2023 | Lỗi: "Day must be a whole number" |
| TC-V03 | Khoảng trắng được cắt | " 7 " | 6 | 2023 | Hợp lệ (7/6/2023) |

## B. Thuật toán ngày tháng (EP + biên)
| TC | Phân vùng / biên | Day | Month | Year | Mong đợi |
|----|------------------|-----|-------|------|----------|
| TC-D01 | Ngày hợp lệ điển hình | 15 | 6 | 2023 | VALID |
| TC-D02 | Biên dưới ngày | 1 | 1 | 2023 | VALID |
| TC-D03 | Biên trên tháng 31 ngày | 31 | 1 | 2023 | VALID |
| TC-D04 | Vượt biên tháng 30 ngày | 31 | 4 | 2023 | INVALID |
| TC-D05 | 29/2 năm nhuận | 29 | 2 | 2024 | VALID |
| TC-D06 | 29/2 năm không nhuận | 29 | 2 | 2023 | INVALID |
| TC-D07 | Ngày < 1 | 0 | 6 | 2023 | INVALID |
| TC-D08 | Tháng < 1 | 10 | 0 | 2023 | INVALID |
| TC-D09 | Tháng > 12 | 10 | 13 | 2023 | INVALID |
| TC-D10 | Năm biên dưới hợp lệ | 10 | 6 | 1 | VALID |
| TC-D11 | Năm vượt biên trên | 10 | 6 | 10000 | INVALID |

## C. Năm nhuận (quy tắc 4/100/400)
| TC | Năm | Nhuận? |
|----|-----|--------|
| TC-L01 | 2000 | Có (chia hết 400) |
| TC-L02 | 1900 | Không (chia hết 100, không 400) |
| TC-L03 | 2024 | Có (chia hết 4) |
| TC-L04 | 2023 | Không |

> Các TC này được hiện thực trực tiếp trong `CheckDateTest.java` / `DateUtilsTest.java`
> để Lab2 (unit test) và Lab3 (automation) tái sử dụng — một mạch xuyên suốt 3 lab.
