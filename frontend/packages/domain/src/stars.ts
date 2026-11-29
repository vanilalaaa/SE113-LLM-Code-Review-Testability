/**
 * Quy đổi kết quả phiên học sang Star.
 * Server là trọng tài (BR-23); bản TS chỉ để hiển thị tạm thời khi offline, và phải khớp với
 * backend Java qua test vector `@pela/fixtures/star-cases.json`.
 */

export type SessionKind = 'lesson' | 'listening' | 'daily_challenge' | 'weekly_challenge';

export interface SessionResult {
  kind: SessionKind;
  correctCount: number;
  totalCount: number;
}

/** 0–5 sao/phiên, Weekly Challenge tối đa 6. */
export const MAX_STARS: Record<SessionKind, number> = {
  lesson: 5,
  listening: 5,
  daily_challenge: 5,
  weekly_challenge: 6,
};

/**
 * Mốc phần trăm đúng cho 4, 3, 2 và 1 sao (BR-16). Mốc 5 sao luôn là đúng 100%.
 * Giá trị chính thức đọc từ SYSTEM_SETTING (MNT-3); đây là mặc định theo SRS v4.3.
 */
export const ACCURACY_BANDS = {
  fourStar: 80,
  threeStar: 60,
  twoStar: 40,
  oneStar: 20,
} as const;

/**
 * Số sao của một phiên (BR-16), cộng 1 sao thưởng cho Weekly Challenge khi đúng 100% (BR-17).
 *
 * Không làm tròn tỉ lệ đúng: so sánh `correctCount * 100` với `mốc * totalCount`, nên 11/15 =
 * 73,3% nằm dưới mốc 80% và được 3 sao. Backend Java dùng đúng phép so sánh này.
 */
export function starsForSession(result: SessionResult): number {
  const { kind, correctCount, totalCount } = result;
  if (!Number.isInteger(totalCount) || totalCount <= 0) {
    throw new Error('totalCount must be a positive integer');
  }
  if (!Number.isInteger(correctCount) || correctCount < 0 || correctCount > totalCount) {
    throw new Error('correctCount must be an integer between 0 and totalCount');
  }

  const perfect = correctCount === totalCount;
  const base = perfect ? 5 : baseStars(correctCount, totalCount);

  return kind === 'weekly_challenge' && perfect ? base + 1 : base;
}

function baseStars(correctCount: number, totalCount: number): number {
  if (atLeastPercent(correctCount, totalCount, ACCURACY_BANDS.fourStar)) return 4;
  if (atLeastPercent(correctCount, totalCount, ACCURACY_BANDS.threeStar)) return 3;
  if (atLeastPercent(correctCount, totalCount, ACCURACY_BANDS.twoStar)) return 2;
  if (atLeastPercent(correctCount, totalCount, ACCURACY_BANDS.oneStar)) return 1;
  return 0;
}

/** `correct / total >= percent / 100` nhưng không chia, nên không làm tròn. */
function atLeastPercent(correctCount: number, totalCount: number, percent: number): boolean {
  return correctCount * 100 >= percent * totalCount;
}

/**
 * BR-36: làm lại Lesson hoặc bài nghe chỉ cộng phần tăng so với kết quả tốt nhất trước đó.
 * Làm lại kém hơn thì cộng 0, không bao giờ trừ.
 */
export function starsToAward(previousBest: number, current: number): number {
  if (!Number.isInteger(previousBest) || !Number.isInteger(current)) {
    throw new Error('star ratings must be integers');
  }
  if (previousBest < 0 || current < 0) {
    throw new Error('star ratings must not be negative');
  }
  return Math.max(0, current - previousBest);
}

/** Final Test: 3 lượt, trượt hết thì khoá; cần 30 sao để mở 1 lượt (BR-20). */
export const FINAL_TEST_RULES = {
  attempts: 3,
  starsToUnlockAttempt: 30,
} as const;
