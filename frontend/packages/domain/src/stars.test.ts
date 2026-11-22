import { describe, expect, it } from 'vitest';
import starCases from '@pela/fixtures/star-cases.json';
import { MAX_STARS, starsForSession, starsToAward } from './stars';

/**
 * Bảng quy đổi tham chiếu của PER-8, dùng chung với backend Java
 * (`StarRatingTest` đọc đúng file JSON này), nên hai phía không thể lệch nhau.
 *
 * Mốc Writing (BR-18) chỉ có ở backend: bài Writing luôn do server chấm, client không tính.
 */
describe('starsForSession — BR-16 (phiên theo tỉ lệ đúng)', () => {
  for (const c of starCases.accuracy_cases) {
    it(`${c.id}: ${c.description}`, () => {
      expect(
        starsForSession({
          kind: 'daily_challenge',
          correctCount: c.correct_count,
          totalCount: c.total_count,
        }),
      ).toBe(c.expected_stars);
    });
  }

  it('không làm tròn: 11/15 = 73,3% chỉ được 3 sao', () => {
    expect(starsForSession({ kind: 'lesson', correctCount: 11, totalCount: 15 })).toBe(3);
    expect(starsForSession({ kind: 'lesson', correctCount: 12, totalCount: 15 })).toBe(4);
  });

  it('tổng số câu không hợp lệ thì báo lỗi', () => {
    expect(() => starsForSession({ kind: 'lesson', correctCount: 0, totalCount: 0 })).toThrow();
    expect(() => starsForSession({ kind: 'lesson', correctCount: 1, totalCount: -5 })).toThrow();
    expect(() => starsForSession({ kind: 'lesson', correctCount: 1, totalCount: 1.5 })).toThrow();
  });

  it('số câu đúng không hợp lệ thì báo lỗi', () => {
    expect(() => starsForSession({ kind: 'lesson', correctCount: -1, totalCount: 10 })).toThrow();
    expect(() => starsForSession({ kind: 'lesson', correctCount: 11, totalCount: 10 })).toThrow();
  });
});

describe('starsForSession — BR-17 (Weekly Challenge)', () => {
  for (const c of starCases.weekly_cases) {
    it(`${c.id}: ${c.description}`, () => {
      expect(
        starsForSession({
          kind: 'weekly_challenge',
          correctCount: c.correct_count,
          totalCount: c.total_count,
        }),
      ).toBe(c.expected_stars);
    });
  }

  it('sao thưởng chỉ dành cho Weekly Challenge, không có ở Daily', () => {
    const perfect = { correctCount: 10, totalCount: 10 } as const;
    expect(starsForSession({ kind: 'weekly_challenge', ...perfect })).toBe(6);
    expect(starsForSession({ kind: 'daily_challenge', ...perfect })).toBe(5);
  });

  it('không vượt số sao tối đa của loại phiên', () => {
    expect(starsForSession({ kind: 'weekly_challenge', correctCount: 40, totalCount: 40 })).toBe(
      MAX_STARS.weekly_challenge,
    );
    expect(starsForSession({ kind: 'daily_challenge', correctCount: 15, totalCount: 15 })).toBe(
      MAX_STARS.daily_challenge,
    );
  });
});

describe('starsToAward — BR-36 (làm lại chỉ cộng phần tăng)', () => {
  for (const c of starCases.replay_cases) {
    it(`${c.id}: ${c.description}`, () => {
      expect(starsToAward(c.previous_best, c.current)).toBe(c.expected_award);
    });
  }

  it('sao âm hoặc không nguyên thì báo lỗi', () => {
    expect(() => starsToAward(-1, 3)).toThrow();
    expect(() => starsToAward(3, -1)).toThrow();
    expect(() => starsToAward(1.5, 3)).toThrow();
  });
});
