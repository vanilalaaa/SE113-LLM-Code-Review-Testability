# Phiếu gán nhãn testability smell — lớp PELA

Sinh từ git sha `8374eb0`. **Số dòng dưới đây là số dòng dùng để gán nhãn và để chấm LLM** (khớp ±3 dòng),
nên prompt gửi Gemini cũng phải dùng đúng bản file ở sha này. Code đổi thì sinh lại phiếu.

Mỗi người gán **độc lập**, không xem bản của người kia, ghi vào `labels/<id>_<tên>.json`:

```json
{ "id": "P01", "annotator": "vy", "smells": [
  { "code": "CTL-2", "line": 27, "reason": "..." }
], "note": "" }
```

- Lớp không có smell nào: vẫn tạo file với `"smells": []` và ghi lý do vào `note`.
- Không chắc: không gán, ghi vào `note`. Muốn ghi lại một chỗ đã xét mà **không** phải smell: thêm `"is_smell": false`
  (script chấm bỏ qua dòng này).
- Chấm và đồng thuận: `python -I research/harness/score_smells.py agreement` rồi `... score`.

| Nhóm | Mã | Dấu hiệu |
|---|---|---|
| Controllability | CTL-1 | `new` một service/repository bên trong method |
| | CTL-2 | Gọi hàm không xác định: `now()`, `currentTimeMillis()`, `new Random()` |
| | CTL-3 | Phụ thuộc trực tiếp I/O, mạng, DB, file |
| | CTL-4 | Static/singleton có trạng thái |
| Observability | OBS-1 | Method void đổi trạng thái ẩn, không kiểm tra được |
| | OBS-2 | Nuốt exception (catch rỗng hoặc chỉ log) |
| | OBS-3 | In ra console thay vì trả về |
| Complexity | CPX-1 | Method dài (>40 dòng), nhiều nhánh (>6), trộn nghiệp vụ với hạ tầng |


## P01 — `com.pela.identity.domain.LockoutPolicy` (35 dòng)

`backend/src/main/java/com/pela/identity/domain/LockoutPolicy.java`

```java
  1  package com.pela.identity.domain;
  2  
  3  import java.time.Duration;
  4  import java.time.Instant;
  5  
  6  /**
  7   * Auth.Login.Lockout (SEC-5): sai {@code maxAttempts} lần liên tiếp trong {@code window} thì khoá
  8   * {@code lockDuration}. Đăng nhập đúng thì xoá bộ đếm. Ngưỡng đọc từ system_setting.
  9   */
 10  public record LockoutPolicy(int maxAttempts, Duration window, Duration lockDuration) {
 11  
 12      public LockoutPolicy {
 13          if (maxAttempts < 1 || window.isNegative() || window.isZero() || lockDuration.isNegative() || lockDuration.isZero()) {
 14              throw new IllegalArgumentException("Invalid lockout policy");
 15          }
 16      }
 17  
 18      public LoginState onFailure(LoginState current, Instant now) {
 19          if (current.isLockedAt(now)) {
 20              return current;
 21          }
 22          boolean windowOpen = current.windowStartedAt() != null
 23                  && now.isBefore(current.windowStartedAt().plus(window));
 24          int failures = windowOpen ? current.failedCount() + 1 : 1;
 25          Instant windowStart = windowOpen ? current.windowStartedAt() : now;
 26          if (failures >= maxAttempts) {
 27              return new LoginState(0, null, now.plus(lockDuration));
 28          }
 29          return new LoginState(failures, windowStart, null);
 30      }
 31  
 32      public LoginState onSuccess() {
 33          return LoginState.CLEAN;
 34      }
 35  }
```

## P02 — `com.pela.identity.application.usecase.AccountStanding` (38 dòng)

`backend/src/main/java/com/pela/identity/application/usecase/AccountStanding.java`

```java
  1  package com.pela.identity.application.usecase;
  2  
  3  import com.pela.identity.application.port.in.ReleaseExpiredSuspensionUseCase;
  4  import com.pela.identity.domain.UserAccount;
  5  import com.pela.shared.application.port.out.SettingsPort;
  6  import java.time.Instant;
  7  import org.springframework.stereotype.Component;
  8  
  9  /**
 10   * Quy tắc chung "tài khoản còn được dùng không" cho login, refresh và mọi request đã xác thực:
 11   * suspended còn hạn → ACCOUNT_SUSPENDED; suspended hết hạn → mở khoá (use case chung với job);
 12   * pending_deletion → ACCOUNT_PENDING_DELETION kèm ngày xoá (BR-33).
 13   */
 14  @Component
 15  class AccountStanding {
 16  
 17      static final String DELETION_GRACE_SETTING = "account.deletion_grace_days";
 18  
 19      private final SettingsPort settings;
 20      private final ReleaseExpiredSuspensionUseCase release;
 21  
 22      AccountStanding(SettingsPort settings, ReleaseExpiredSuspensionUseCase release) {
 23          this.settings = settings;
 24          this.release = release;
 25      }
 26  
 27      void requireUsable(UserAccount account, Instant now) {
 28          if (account.isSuspendedAt(now)) {
 29              throw AuthErrors.accountSuspended(account);
 30          }
 31          if (account.suspensionExpiredAt(now)) {
 32              release.releaseIfExpired(account.userId());
 33          }
 34          if (account.isPendingDeletion()) {
 35              throw AuthErrors.accountPendingDeletion(account.deletionScheduledAt(settings.requiredInt(DELETION_GRACE_SETTING)));
 36          }
 37      }
 38  }
```

## P03 — `com.pela.rag.application.usecase.DuplicatePromptService` (74 dòng)

`backend/src/main/java/com/pela/rag/application/usecase/DuplicatePromptService.java`

```java
  1  package com.pela.rag.application.usecase;
  2  
  3  import com.pela.rag.application.port.in.FindDuplicateWritingPromptsUseCase;
  4  import com.pela.rag.application.port.in.SimilarWritingPrompt;
  5  import com.pela.rag.application.port.out.WritingPromptVectorPort;
  6  import com.pela.shared.application.port.out.EmbeddingPort;
  7  import com.pela.shared.application.port.out.EmbeddingPort.TaskType;
  8  import com.pela.shared.application.port.out.SettingsPort;
  9  import com.pela.shared.domain.vector.VectorMath;
 10  import java.util.ArrayList;
 11  import java.util.Comparator;
 12  import java.util.List;
 13  import java.util.UUID;
 14  import org.springframework.stereotype.Service;
 15  
 16  /** Admin.QuestionBank.Duplicates: cảnh báo đề Writing sắp nhập giống đề đang dùng hoặc giống đề khác trong file. */
 17  @Service
 18  public class DuplicatePromptService implements FindDuplicateWritingPromptsUseCase {
 19  
 20      static final String THRESHOLD_SETTING = "import.duplicate_similarity";
 21      static final String MAX_RESULTS_SETTING = "import.duplicate_max_results";
 22  
 23      private final WritingPromptVectorPort prompts;
 24      private final EmbeddingPort embedding;
 25      private final SettingsPort settings;
 26  
 27      public DuplicatePromptService(WritingPromptVectorPort prompts, EmbeddingPort embedding, SettingsPort settings) {
 28          this.prompts = prompts;
 29          this.embedding = embedding;
 30          this.settings = settings;
 31      }
 32  
 33      @Override
 34      public List<SimilarWritingPrompt> duplicates(String promptText, UUID excludeQuestionId) {
 35          return existingDuplicates(embed(promptText), excludeQuestionId);
 36      }
 37  
 38      @Override
 39      public List<DuplicateWarning> checkImport(List<NewPrompt> newPrompts) {
 40          double threshold = settings.requiredDouble(THRESHOLD_SETTING);
 41          List<float[]> vectors = newPrompts.stream().map(p -> embed(p.text())).toList();
 42          List<DuplicateWarning> warnings = new ArrayList<>();
 43          for (int i = 0; i < newPrompts.size(); i++) {
 44              List<InFileDuplicate> inFile = new ArrayList<>();
 45              for (int j = 0; j < newPrompts.size(); j++) {
 46                  if (j == i) {
 47                      continue;
 48                  }
 49                  double similarity = VectorMath.cosineSimilarity(vectors.get(i), vectors.get(j));
 50                  if (similarity >= threshold) {
 51                      inFile.add(new InFileDuplicate(j, newPrompts.get(j).topic(), newPrompts.get(j).cefrLevel(),
 52                              similarity));
 53                  }
 54              }
 55              inFile.sort(Comparator.comparingDouble(InFileDuplicate::similarity).reversed()
 56                      .thenComparingInt(InFileDuplicate::otherIndex));
 57              List<SimilarWritingPrompt> existing = existingDuplicates(vectors.get(i), null);
 58              if (!existing.isEmpty() || !inFile.isEmpty()) {
 59                  warnings.add(new DuplicateWarning(i, existing, inFile));
 60              }
 61          }
 62          return warnings;
 63      }
 64  
 65      private List<SimilarWritingPrompt> existingDuplicates(float[] vector, UUID excludeQuestionId) {
 66          return prompts.similarAtLeast(vector, settings.requiredDouble(THRESHOLD_SETTING),
 67                  settings.requiredInt(MAX_RESULTS_SETTING), excludeQuestionId);
 68      }
 69  
 70      /** Đề so với đề (cùng loại văn bản) nên dùng RETRIEVAL_DOCUMENT như lúc lưu. */
 71      private float[] embed(String text) {
 72          return embedding.embed(text, TaskType.RETRIEVAL_DOCUMENT);
 73      }
 74  }
```

## P04 — `com.pela.rag.application.usecase.PromptEmbeddingService` (103 dòng)

`backend/src/main/java/com/pela/rag/application/usecase/PromptEmbeddingService.java`

```java
  1  package com.pela.rag.application.usecase;
  2  
  3  import com.pela.rag.application.port.in.BackfillPromptEmbeddingsUseCase;
  4  import com.pela.rag.application.port.in.EmbedWritingPromptUseCase;
  5  import com.pela.rag.application.port.out.PacingPort;
  6  import com.pela.rag.application.port.out.WritingPromptVectorPort;
  7  import com.pela.rag.application.port.out.WritingPromptVectorPort.BackfillCandidate;
  8  import com.pela.shared.application.port.out.AiCallException;
  9  import com.pela.shared.application.port.out.EmbeddingPort;
 10  import com.pela.shared.application.port.out.EmbeddingPort.TaskType;
 11  import com.pela.shared.application.port.out.SettingsPort;
 12  import com.pela.shared.domain.exception.NotFoundException;
 13  import java.time.Duration;
 14  import java.util.HashSet;
 15  import java.util.List;
 16  import java.util.Set;
 17  import java.util.UUID;
 18  import org.slf4j.Logger;
 19  import org.slf4j.LoggerFactory;
 20  import org.springframework.stereotype.Service;
 21  
 22  /** BR-14: embedding đề Writing khi Admin lưu/sửa, và tạo bù theo lô (EmbedMissingPromptsJob). */
 23  @Service
 24  public class PromptEmbeddingService implements EmbedWritingPromptUseCase, BackfillPromptEmbeddingsUseCase {
 25  
 26      static final String MODEL_SETTING = "ai.model.embedding";
 27      static final String BATCH_SIZE_SETTING = "rag.embedding.backfill_batch_size";
 28      static final String PAUSE_SETTING = "rag.embedding.backfill_pause_ms";
 29  
 30      private static final Logger log = LoggerFactory.getLogger(PromptEmbeddingService.class);
 31  
 32      private final WritingPromptVectorPort prompts;
 33      private final EmbeddingPort embedding;
 34      private final SettingsPort settings;
 35      private final PacingPort pacing;
 36  
 37      public PromptEmbeddingService(WritingPromptVectorPort prompts, EmbeddingPort embedding, SettingsPort settings,
 38              PacingPort pacing) {
 39          this.prompts = prompts;
 40          this.embedding = embedding;
 41          this.settings = settings;
 42          this.pacing = pacing;
 43      }
 44  
 45      @Override
 46      public PromptEmbedding embedForStorage(String promptText) {
 47          String model = settings.requiredString(MODEL_SETTING);
 48          return new PromptEmbedding(embedding.embed(promptText, TaskType.RETRIEVAL_DOCUMENT), model);
 49      }
 50  
 51      @Override
 52      public void reembed(UUID questionId) {
 53          String text = prompts.promptText(questionId)
 54                  .orElseThrow(() -> new NotFoundException("PROMPT_NOT_FOUND", "Writing prompt not found", null));
 55          PromptEmbedding e = embedForStorage(text);
 56          prompts.storeEmbedding(questionId, e.vector(), e.model());
 57      }
 58  
 59      @Override
 60      public BackfillResult backfill() {
 61          String model = settings.requiredString(MODEL_SETTING);
 62          int batchSize = settings.requiredInt(BATCH_SIZE_SETTING);
 63          Duration pause = Duration.ofMillis(settings.requiredInt(PAUSE_SETTING));
 64          Set<UUID> attempted = new HashSet<>();
 65          int reembedded = 0;
 66          int activated = 0;
 67          int failed = 0;
 68          boolean first = true;
 69          while (true) {
 70              List<BackfillCandidate> batch = prompts.backfillCandidates(model, batchSize, attempted);
 71              if (batch.isEmpty()) {
 72                  break;
 73              }
 74              if (!first) {
 75                  pacing.pause(pause);
 76              }
 77              first = false;
 78              for (BackfillCandidate c : batch) {
 79                  attempted.add(c.questionId());
 80                  float[] vector;
 81                  try {
 82                      vector = embedding.embed(c.questionText(), TaskType.RETRIEVAL_DOCUMENT);
 83                  } catch (AiCallException e) {
 84                      if (e.kind() == AiCallException.Kind.RATE_LIMITED) {
 85                          log.warn("Prompt embedding backfill stopped by rate limit: reembedded={}, activated={}",
 86                                  reembedded, activated);
 87                          return new BackfillResult(reembedded, activated, failed, true);
 88                      }
 89                      failed++;
 90                      log.warn("Prompt embedding failed: question={}, kind={}", c.questionId(), e.kind());
 91                      continue;
 92                  }
 93                  if (c.pendingActivation()) {
 94                      activated += prompts.storeEmbeddingAndActivate(c.questionId(), vector, model) ? 1 : 0;
 95                  } else {
 96                      reembedded += prompts.storeEmbedding(c.questionId(), vector, model) ? 1 : 0;
 97                  }
 98              }
 99          }
100          log.info("Prompt embedding backfill done: reembedded={}, activated={}, failed={}", reembedded, activated, failed);
101          return new BackfillResult(reembedded, activated, failed, false);
102      }
103  }
```

## P05 — `com.pela.writing.application.usecase.WritingGradingService` (281 dòng)

`backend/src/main/java/com/pela/writing/application/usecase/WritingGradingService.java`

```java
  1  package com.pela.writing.application.usecase;
  2  
  3  import com.fasterxml.jackson.annotation.JsonProperty;
  4  import com.pela.identity.application.port.in.GetCurrentUserUseCase;
  5  import com.pela.identity.domain.UserAccount;
  6  import com.pela.roadmap.application.port.in.VocabularyCatalogUseCase;
  7  import com.pela.shared.application.port.out.AiCallException;
  8  import com.pela.shared.application.port.out.ClockPort;
  9  import com.pela.shared.application.port.out.ContentFilterPort;
 10  import com.pela.shared.application.port.out.IdGeneratorPort;
 11  import com.pela.shared.application.port.out.LlmPort;
 12  import com.pela.shared.application.port.out.LlmPort.LlmResult;
 13  import com.pela.shared.application.port.out.SettingsPort;
 14  import com.pela.srs.application.port.in.ReviewQueueUseCase;
 15  import com.pela.writing.application.port.in.GradeWritingUseCase;
 16  import com.pela.writing.application.port.out.WritingGradedEventPort;
 17  import com.pela.writing.application.port.out.WritingGradedEventPort.WritingGraded;
 18  import com.pela.writing.application.port.out.WritingPromptPort;
 19  import com.pela.writing.application.port.out.WritingSubmissionPort;
 20  import com.pela.writing.application.port.out.WritingSubmissionPort.Claimed;
 21  import com.pela.writing.application.port.out.WritingSubmissionPort.GradedSubmission;
 22  import com.pela.writing.application.port.out.WritingSubmissionPort.IssueRecord;
 23  import com.pela.writing.application.port.out.WritingSubmissionPort.SuggestionToSave;
 24  import com.pela.writing.domain.CefrLevel;
 25  import com.pela.writing.domain.TextAnalysis;
 26  import com.pela.writing.domain.TextAnalysis.RepeatedWord;
 27  import com.pela.writing.domain.TextAnalysis.Sentence;
 28  import com.pela.writing.domain.WorthLearningWords;
 29  import com.pela.writing.domain.WorthLearningWords.CatalogueWord;
 30  import com.pela.writing.domain.WritingGrading;
 31  import com.pela.writing.domain.WritingGrading.AiIssue;
 32  import com.pela.writing.domain.WritingGrading.CriterionScores;
 33  import com.pela.writing.domain.WritingGrading.LocatedIssue;
 34  import com.pela.writing.domain.WritingGrading.StarBand;
 35  import java.time.Duration;
 36  import java.time.Instant;
 37  import java.time.LocalDate;
 38  import java.time.ZoneId;
 39  import java.util.ArrayList;
 40  import java.util.Arrays;
 41  import java.util.HashMap;
 42  import java.util.LinkedHashMap;
 43  import java.util.List;
 44  import java.util.Map;
 45  import java.util.Set;
 46  import java.util.UUID;
 47  import java.util.stream.Collectors;
 48  import org.slf4j.Logger;
 49  import org.slf4j.LoggerFactory;
 50  import org.springframework.stereotype.Service;
 51  
 52  /**
 53   * UC-23: chấm bài bằng luật + một lần gọi LLM (thử lại 1 lần khi lỗi), kiểm tra và lọc kết quả, lưu điểm/sao, đẩy
 54   * từ đáng học vào hàng ôn (BR-9). Lỗi hai lần → retry_queued; hết lượt → failed. Không log nội dung bài viết.
 55   */
 56  @Service
 57  public class WritingGradingService implements GradeWritingUseCase {
 58  
 59      static final String TEMPLATE = "writing_grading";
 60      static final String TIMEOUT_SETTING = "ai.grading_timeout_ms";
 61      static final String MAX_ATTEMPTS_SETTING = "writing.grading_max_attempts";
 62      static final String RETRY_DELAY_SETTING = "writing.grading_retry_delay_minutes";
 63      static final String REPETITION_SETTING = "writing.repetition_min_count";
 64      static final String VOCAB_MAX_SETTING = "writing.vocab_suggestions_max";
 65      static final String STAR_BANDS_SETTING = "star.writing_bands";
 66  
 67      private static final Logger log = LoggerFactory.getLogger(WritingGradingService.class);
 68  
 69      private final WritingSubmissionPort submissions;
 70      private final WritingPromptPort prompts;
 71      private final LlmPort llm;
 72      private final ContentFilterPort contentFilter;
 73      private final GetCurrentUserUseCase users;
 74      private final VocabularyCatalogUseCase vocabulary;
 75      private final ReviewQueueUseCase reviewQueue;
 76      private final SettingsPort settings;
 77      private final ClockPort clock;
 78      private final IdGeneratorPort ids;
 79      private final WritingGradedEventPort gradedEvents;
 80  
 81      public WritingGradingService(WritingSubmissionPort submissions, WritingPromptPort prompts, LlmPort llm,
 82              ContentFilterPort contentFilter, GetCurrentUserUseCase users, VocabularyCatalogUseCase vocabulary,
 83              ReviewQueueUseCase reviewQueue, SettingsPort settings, ClockPort clock, IdGeneratorPort ids,
 84              WritingGradedEventPort gradedEvents) {
 85          this.submissions = submissions;
 86          this.prompts = prompts;
 87          this.llm = llm;
 88          this.contentFilter = contentFilter;
 89          this.users = users;
 90          this.vocabulary = vocabulary;
 91          this.reviewQueue = reviewQueue;
 92          this.settings = settings;
 93          this.clock = clock;
 94          this.ids = ids;
 95          this.gradedEvents = gradedEvents;
 96      }
 97  
 98      @Override
 99      public int gradeDue(int batchSize) {
100          List<UUID> due = submissions.dueForGrading(clock.now(), batchSize);
101          due.forEach(this::gradeOne);
102          return due.size();
103      }
104  
105      @Override
106      public void gradeOne(UUID submissionId) {
107          Duration timeout = Duration.ofMillis(settings.requiredInt(TIMEOUT_SETTING));
108          Instant now = clock.now();
109          // Giữ bài đủ lâu cho 2 lần gọi AI; worker chết giữa chừng thì job nhận lại sau khi hết hạn giữ
110          Claimed claimed = submissions.claim(submissionId, now, now.plus(timeout.multipliedBy(2)).plusSeconds(60))
111                  .orElse(null);
112          if (claimed == null) {
113              return;
114          }
115          UserAccount learner = users.currentUser(claimed.userId());
116          String text = claimed.text();
117          List<Sentence> sentences = TextAnalysis.splitSentences(text);
118          List<RepeatedWord> repeated = TextAnalysis.repeatedContentWords(text, settings.requiredInt(REPETITION_SETTING));
119  
120          LlmResult<GradingResponse> result;
121          try {
122              Map<String, String> vars = promptVariables(claimed, learner, sentences, repeated);
123              result = callWithOneRetry(vars, timeout);
124          } catch (AiCallException e) {
125              handleFailure(claimed, e);
126              return;
127          } catch (RuntimeException e) {
128              // Lỗi cấu hình/lập trình (vd thiếu prompt active): không giữ bài mãi, tính như một lượt lỗi
129              log.error("Writing grading error: submission={}, {}", claimed.submissionId(), e.getClass().getSimpleName());
130              handleFailure(claimed, new AiCallException(AiCallException.Kind.UPSTREAM_ERROR, "grading error", e));
131              return;
132          }
133          saveResult(claimed, learner, sentences, repeated, result);
134      }
135  
136      private LlmResult<GradingResponse> callWithOneRetry(Map<String, String> vars, Duration timeout) {
137          try {
138              return llm.generateJson(TEMPLATE, vars, GradingResponse.class, timeout);
139          } catch (AiCallException first) {
140              if (first.kind() == AiCallException.Kind.SAFETY_BLOCKED) {
141                  throw first;
142              }
143              // Writing.Grade.Timeout: thử lại một lần
144              return llm.generateJson(TEMPLATE, vars, GradingResponse.class, timeout);
145          }
146      }
147  
148      private void handleFailure(Claimed claimed, AiCallException e) {
149          int maxAttempts = settings.requiredInt(MAX_ATTEMPTS_SETTING);
150          // Bài bị bộ lọc an toàn chặn thì chấm lại cũng vô ích; hết lượt chấm cũng dừng. Không trừ quota (BR-29).
151          if (e.kind() == AiCallException.Kind.SAFETY_BLOCKED || claimed.attempts() >= maxAttempts) {
152              submissions.markFailed(claimed.submissionId());
153              log.warn("Writing grading failed: submission={}, attempt={}, kind={}", claimed.submissionId(),
154                      claimed.attempts(), e.kind());
155          } else {
156              Instant next = clock.now().plus(Duration.ofMinutes(settings.requiredInt(RETRY_DELAY_SETTING)));
157              submissions.markRetryQueued(claimed.submissionId(), next);
158              log.info("Writing grading queued for retry: submission={}, attempt={}, kind={}", claimed.submissionId(),
159                      claimed.attempts(), e.kind());
160          }
161      }
162  
163      private Map<String, String> promptVariables(Claimed claimed, UserAccount learner, List<Sentence> sentences,
164              List<RepeatedWord> repeated) {
165          WritingPromptPort.BankPrompt prompt = claimed.promptQuestionId() == null ? null
166                  : prompts.activePrompt(claimed.promptQuestionId()).orElse(null);
167          int min = prompt != null && prompt.minWords() != null ? Math.max(WritingSubmissionService.MIN_WORDS, prompt.minWords())
168                  : WritingSubmissionService.MIN_WORDS;
169          int max = prompt != null && prompt.maxWords() != null ? Math.min(WritingSubmissionService.MAX_WORDS, prompt.maxWords())
170                  : WritingSubmissionService.MAX_WORDS;
171          Map<String, String> vars = new HashMap<>();
172          vars.put("level", learner.cefrLevel() == null ? "unknown (assume A2)" : learner.cefrLevel());
173          vars.put("prompt_text", claimed.promptText() == null ? "(free writing, no prompt)" : claimed.promptText());
174          vars.put("scoring_note", prompt == null || prompt.rubricHint() == null ? "(none)" : prompt.rubricHint());
175          vars.put("min_words", String.valueOf(min));
176          vars.put("max_words", String.valueOf(max));
177          vars.put("word_count", String.valueOf(claimed.wordCount()));
178          vars.put("numbered_sentences", sentences.stream()
179                  .map(s -> "[" + s.index() + "] " + s.text())
180                  .collect(Collectors.joining("\n")));
181          vars.put("repeated_words", repeated.isEmpty() ? "(none)" : repeated.stream()
182                  .map(r -> r.word() + " (" + r.count() + "x)")
183                  .collect(Collectors.joining(", ")));
184          return vars;
185      }
186  
187      private void saveResult(Claimed claimed, UserAccount learner, List<Sentence> sentences, List<RepeatedWord> repeated,
188              LlmResult<GradingResponse> result) {
189          GradingResponse response = result.value();
190          String text = claimed.text();
191  
192          // UC-23 bước 4: định vị issue, bỏ issue không định vị được, style = gợi ý
193          List<LocatedIssue> located = WritingGrading.locate(text, sentences, response.issues().stream()
194                  .map(i -> new AiIssue(i.sentenceIndex(), i.original(), i.suggestion(), i.category(), i.severity(),
195                          i.explanationVi()))
196                  .toList());
197          // BR-15: lọc nội dung AI sinh trước khi lưu/hiển thị
198          List<IssueRecord> issues = located.stream()
199                  .filter(i -> isClean(i.suggestion()) && isClean(i.explanationVi()))
200                  .map(i -> new IssueRecord(ids.newId(), i))
201                  .toList();
202          List<String> rewrites = response.rewrites().stream().filter(r -> !r.isBlank() && isClean(r)).toList();
203          boolean commentClean = isClean(response.comment());
204  
205          CriterionScores criteria = new CriterionScores(response.criteria().taskAchievement(),
206                  response.criteria().coherence(), response.criteria().vocabulary(), response.criteria().grammar());
207          int score = criteria.total();
208          int stars = WritingGrading.stars(score, Arrays.stream(settings.requiredJson(STAR_BANDS_SETTING, BandSetting[].class))
209                  .map(b -> new StarBand(b.minScore(), b.stars()))
210                  .toList());
211  
212          List<SuggestionToSave> suggestions = selectWords(claimed.userId(), learner, repeated, response);
213  
214          Map<String, Object> aiFeedback = new LinkedHashMap<>();
215          aiFeedback.put("comment", commentClean ? response.comment() : null);
216          aiFeedback.put("rewrites", rewrites);
217          if (!commentClean) {
218              aiFeedback.put("comment_filtered", true);
219          }
220          Instant gradedAt = clock.now();
221          boolean saved = submissions.saveGraded(new GradedSubmission(claimed.submissionId(), score, criteria, stars,
222                  aiFeedback, result.templateVersion(), result.model(), gradedAt, issues, suggestions));
223          if (!saved) {
224              return;
225          }
226          // Ngay sau commit: gamification (star_event, streak, Final Test, thông báo) — hiện là no-op
227          gradedEvents.writingGraded(new WritingGraded(claimed.submissionId(), claimed.userId(), stars, gradedAt));
228          log.info("Writing graded: submission={}, score={}, stars={}, issues={}, words={}, template v{}, model={}",
229                  claimed.submissionId(), score, stars, issues.size(), suggestions.size(), result.templateVersion(),
230                  result.model());
231      }
232  
233      /** BR-30 chọn từ; từ có sẵn trong kho chung được đẩy vào hàng ôn hôm nay (BR-9), từ khác chờ learner bấm thêm. */
234      private List<SuggestionToSave> selectWords(UUID userId, UserAccount learner, List<RepeatedWord> repeated,
235              GradingResponse response) {
236          List<String> words = response.vocabCandidates().stream().map(GradingResponse.VocabCandidate::word)
237                  .filter(w -> w != null && !w.isBlank()).toList();
238          Map<String, CatalogueWord> catalogue = new HashMap<>();
239          vocabulary.findCurated(words).forEach((word, entry) ->
240                  catalogue.put(word, new CatalogueWord(entry.vocabId(), CefrLevel.parse(entry.cefrLevel()))));
241          Set<String> inPool = reviewQueue.wordsInReviewPool(userId, words);
242          Set<String> repeatedWords = repeated.stream().map(RepeatedWord::word).collect(Collectors.toSet());
243  
244          List<WorthLearningWords.Selected> selected = WorthLearningWords.select(
245                  response.vocabCandidates().stream()
246                          .filter(c -> isClean(c.meaningVi()))
247                          .map(c -> new WorthLearningWords.Candidate(c.learnerForm(), c.word(), c.reason(), c.meaningVi(), c.cefrLevel()))
248                          .toList(),
249                  new WorthLearningWords.Context(CefrLevel.parse(learner.cefrLevel()), repeatedWords, catalogue, inPool,
250                          settings.requiredInt(VOCAB_MAX_SETTING)));
251  
252          LocalDate today = LocalDate.ofInstant(clock.now(), zoneOf(learner));
253          List<SuggestionToSave> result = new ArrayList<>();
254          for (WorthLearningWords.Selected word : selected) {
255              if (word.catalogueWord().isPresent()) {
256                  UUID vocabId = word.catalogueWord().get().vocabId();
257                  UUID cardId = reviewQueue.pushForReviewToday(userId, vocabId, today);
258                  result.add(new SuggestionToSave(ids.newId(), userId, word, "auto_added", vocabId, cardId));
259              } else {
260                  result.add(new SuggestionToSave(ids.newId(), userId, word, "suggested", null, null));
261              }
262          }
263          return result;
264      }
265  
266      private boolean isClean(String text) {
267          return text == null || text.isBlank() || contentFilter.check(text).allowed();
268      }
269  
270      private static ZoneId zoneOf(UserAccount learner) {
271          try {
272              return ZoneId.of(learner.timezone());
273          } catch (Exception e) {
274              return ZoneId.of("Asia/Ho_Chi_Minh");
275          }
276      }
277  
278      /** Một phần tử của setting star.writing_bands. */
279      record BandSetting(@JsonProperty("min_score") int minScore, int stars) {
280      }
281  }
```
