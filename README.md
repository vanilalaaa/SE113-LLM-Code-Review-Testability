# SE113 Date Checker — mini app (minh chứng kiểm thử)

Ứng dụng nhỏ **kiểm tra tính hợp lệ của ngày tháng**, dùng làm *đối tượng kiểm thử* cho
đề tài **LLM-Assisted Code Review for Testability** và cho **Lab1/Lab2/Lab3** của môn SE113.

## Vì sao app này đủ tốt để kiểm thử (ít bị phản biện)
- Chứa đúng hai hàm lab yêu cầu: `DateUtils.dayInMonth(month, year)` và `DateUtils.checkDate(day, month, year)`.
- Logic nhiều nhánh rõ ràng (năm nhuận, độ dài tháng, biên ngày) → **branch/statement coverage**, **data-flow** và **mutation** đều có ý nghĩa.
- Tách 3 tầng: thuật toán thuần (`DateUtils`) · kiểm tra nhập liệu (`InputValidator`) · GUI (`DateCheckerFrame`)
  → dễ unit-test, GUI không chứa logic (đúng tinh thần *design for testability*).

## Cấu trúc
```
date-checker/
├─ pom.xml                      # JUnit5 + JaCoCo (coverage) + PIT (mutation)
├─ src/main/java/app/
│  ├─ DateUtils.java            # isLeapYear, dayInMonth, checkDate  (Lab2/Lab3)
│  ├─ InputValidator.java       # parseInt, validateDate            (Lab1 validation)
│  ├─ DateCheckerFrame.java     # GUI Swing                         (Lab1 GUI)
│  └─ Main.java                 # chạy GUI, hoặc headless có tham số
└─ src/test/java/app/
   ├─ DateUtilsTest.java        # EP/BVA + branch (DayInMonth)
   ├─ CheckDateTest.java        # EP/BVA + branch (CheckDate)
   └─ InputValidatorTest.java   # validation + data-flow def-use
```

## Chạy nhanh (không cần Maven)
```bash
# biên dịch phần lõi và chạy thử headless
javac -d out src/main/java/app/*.java
java -cp out app.Main 29 2 2024     # -> 29/02/2024 is a VALID date
java -cp out app.Main 29 2 2023     # -> 29/2/2023 is an INVALID date
java -cp out app.Main               # -> mở cửa sổ GUI
```

## Chạy đầy đủ bằng Maven (unit test + coverage + mutation)
```bash
mvn test                                         # chạy JUnit + sinh báo cáo JaCoCo
#   -> target/site/jacoco/index.html   (coverage — Lab2/Lab3, Vy)
mvn org.pitest:pitest-maven:mutationCoverage     # mutation score (Van)
#   -> target/pit-reports/index.html
```

## Ánh xạ Lab
| Lab | Nội dung | Chạm vào |
|-----|----------|----------|
| **Lab1 — Writing Test Case** | test case cho GUI layout, validation input, thuật toán ngày tháng | `DateCheckerFrame`, `InputValidator`, `CheckDateTest` (EP/BVA) |
| **Lab2 — Unit Test Case** | unit test cho `DayInMonth`, `CheckDate` | `DateUtilsTest`, `CheckDateTest` (branch/statement) |
| **Lab3 — Automation Test** | tự động hoá các unit test, chạy & xem kết quả | `mvn test` (JUnit runner thay cho NUnit) + báo cáo JaCoCo/PIT |

> Ghi chú: Lab gốc dùng NUnit (.NET). Nhóm dùng **JUnit (Java)** làm công cụ tương đương
> — vẫn đúng kỹ thuật (unit test + automation), phù hợp đề tài Java. Nêu rõ điều này trong báo cáo để tránh phản biện.
