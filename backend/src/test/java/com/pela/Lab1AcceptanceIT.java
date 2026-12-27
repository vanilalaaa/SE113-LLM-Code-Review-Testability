package com.pela;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.hasItem;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.pela.challenge.domain.ChallengePolicy;
import com.pela.challenge.domain.ChallengeType;
import com.pela.gamification.application.port.in.RecomputeLeaderboardUseCase;
import com.pela.gamification.application.port.in.RecordAchievementUseCase;
import com.pela.gamification.application.port.in.RecordSessionCompletedUseCase;
import com.pela.gamification.application.port.in.RecordSessionCompletedUseCase.Command;
import com.pela.gamification.domain.SessionSource;
import com.pela.shared.application.port.out.StoragePort;
import com.pela.srs.application.port.out.ReviewCardPort;
import com.pela.support.LearningContentFixture;
import com.pela.support.MutableClock;
import com.pela.support.PostgresIntegrationTest;
import com.pela.writing.application.port.out.WritingGradedEventPort;
import com.pela.writing.application.port.out.WritingGradedEventPort.WritingGraded;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * SE113 Lab 1: chạy đúng bước và giá trị biên của các ca TC-PRF, TC-FRD, TC-WK, TC-LS, TC-SET, TC-GM (Test Spec 4.3,
 * 4.7, 4.9, 4.11, 4.16) mà test của từng module chưa phủ hết. Mỗi test ghi mã ca ở DisplayName.
 */
@AutoConfigureMockMvc
@Import(Lab1AcceptanceIT.TestClock.class)
class Lab1AcceptanceIT extends PostgresIntegrationTest {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final int FIVE_MB = 5 * 1024 * 1024;
    private static final String LEVEL = "C1";

    @TestConfiguration
    static class TestClock {
        @Bean
        @Primary
        MutableClock lab1Clock() {
            return new MutableClock(vn("2026-12-01T10:00:00"));
        }
    }

    @Autowired
    MockMvc mvc;
    @Autowired
    JdbcTemplate jdbc;
    @Autowired
    MutableClock clock;
    @Autowired
    RecordSessionCompletedUseCase sessions;
    @Autowired
    RecordAchievementUseCase achievements;
    @Autowired
    RecomputeLeaderboardUseCase leaderboard;
    @Autowired
    WritingGradedEventPort writingEvents;
    @Autowired
    ReviewCardPort reviewCards;
    @MockitoBean
    StoragePort storage;

    String tag;
    UUID learner;

    @BeforeEach
    void setUp() {
        clock.set(vn("2026-12-01T10:00:00"));
        tag = UUID.randomUUID().toString().replace("-", "").substring(0, 8);
        learner = user("Lan Anh " + tag, "lan" + tag);
    }

    // ------------------------------------------------------------------ Profile

    @Test
    @DisplayName("TC-PRF-01 / BR-32: đổi tên, ngày 9 bị từ chối kèm ngày được đổi, ngày 10 được lưu")
    void displayNameCooldownAtDayNineAndTen() throws Exception {
        Instant first = clock.now();
        json(learner, patch("/v1/account"), "{\"fullName\":\"First\"}").andExpect(status().isOk())
                .andExpect(jsonPath("$.fullName").value("First"));
        clock.set(first.plus(Duration.ofDays(9)));
        json(learner, patch("/v1/account"), "{\"fullName\":\"Second\"}").andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("COOLDOWN_ACTIVE"));
        call(learner, get("/v1/account")).andExpect(jsonPath("$.fullName").value("First"))
                .andExpect(jsonPath("$.fullNameChangeableAt").value(first.plus(Duration.ofDays(10)).toString()));
        clock.set(first.plus(Duration.ofDays(10)));
        json(learner, patch("/v1/account"), "{\"fullName\":\"Third\"}").andExpect(status().isOk())
                .andExpect(jsonPath("$.fullName").value("Third"));
    }

    @Test
    @DisplayName("TC-PRF-02 / BR-32: username ngày 29 bị từ chối, ngày 30 được lưu, trùng thì bị từ chối")
    void usernameCooldownAtDayTwentyNineAndThirty() throws Exception {
        Instant first = clock.now();
        json(learner, patch("/v1/account"), "{\"username\":\"a" + tag + "\"}").andExpect(status().isOk());
        clock.set(first.plus(Duration.ofDays(29)));
        json(learner, patch("/v1/account"), "{\"username\":\"b" + tag + "\"}").andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("COOLDOWN_ACTIVE"));
        clock.set(first.plus(Duration.ofDays(30)));
        user("Taken " + tag, "taken" + tag);
        json(learner, patch("/v1/account"), "{\"username\":\"taken" + tag + "\"}").andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("USERNAME_TAKEN"));
        json(learner, patch("/v1/account"), "{\"username\":\"b" + tag + "\"}").andExpect(status().isOk())
                .andExpect(jsonPath("$.username").value("b" + tag));
    }

    @Test
    @DisplayName("TC-PRF-03: JPG đúng 5 MB và PNG 1 MB được nhận và thu nhỏ; 5 MB + 1 byte và GIF bị từ chối")
    void avatarSizeAndTypeBoundaries() throws Exception {
        avatar("a.jpg", "image/jpeg", image("jpg", FIVE_MB)).andExpect(status().isOk());
        avatar("a.png", "image/png", image("png", 1024 * 1024)).andExpect(status().isOk());
        ArgumentCaptor<byte[]> stored = ArgumentCaptor.forClass(byte[].class);
        verify(storage, times(2)).upload(eq(StoragePort.AVATARS_BUCKET), anyString(), stored.capture(), anyString());
        for (byte[] bytes : stored.getAllValues()) {
            assertThat(ImageIO.read(new ByteArrayInputStream(bytes)).getWidth()).isEqualTo(512);
        }
        avatar("b.jpg", "image/jpeg", image("jpg", FIVE_MB + 1)).andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("AVATAR_TOO_LARGE"));
        avatar("b.gif", "image/gif", image("gif", 0)).andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("AVATAR_UNSUPPORTED_TYPE"));
        verify(storage, times(2)).upload(anyString(), anyString(), any(), anyString());
    }

    @Test
    @DisplayName("TC-PRF-06, 07, 08 / BR-22: hồ sơ của mình đủ số liệu, hồ sơ công khai chỉ trường được phép, 3 huy hiệu")
    void profilesAndFeaturedBadges() throws Exception {
        session(learner, SessionSource.DAILY, 5);
        achievements.friendsCountChanged(learner, () -> 1);
        achievements.wordsMasteredChanged(learner, () -> 50);
        achievements.finalTestPassed(learner, UUID.randomUUID(), clock.now());
        writingEvents.writingGraded(new WritingGraded(UUID.randomUUID(), learner, 4, clock.now()));
        List<String> earned = jdbc.queryForList("SELECT badge_id::text FROM user_badge WHERE user_id = ?", String.class,
                learner);
        assertThat(earned).hasSizeGreaterThanOrEqualTo(4);

        String three = JSON.writeValueAsString(earned.subList(0, 3));
        json(learner, put("/v1/profile/featured-badges"), "{\"badgeIds\":" + three + "}").andExpect(status().isOk());
        json(learner, put("/v1/profile/featured-badges"),
                "{\"badgeIds\":" + JSON.writeValueAsString(earned.subList(0, 4)) + "}")
                .andExpect(status().isUnprocessableEntity());

        call(learner, get("/v1/profile/me")).andExpect(status().isOk())
                .andExpect(jsonPath("$.starTotal").value(9))
                .andExpect(jsonPath("$.currentStreak").value(1))
                .andExpect(jsonPath("$.wordsLearned").value(50))
                .andExpect(jsonPath("$.featuredBadges.length()").value(3));
        call(learner, get("/v1/badges")).andExpect(jsonPath("$[?(@.earnedAt != null)].badgeId",
                containsInAnyOrder(earned.toArray())));

        leaderboard.recompute();
        call(learner, get("/v1/leaderboard").param("scope", "friends").param("period", "all_time"))
                .andExpect(jsonPath("$.me.featuredBadges.length()").value(3));

        JsonNode open = read(call(user("Stranger " + tag, "str" + tag), get("/v1/profile/" + learner))
                .andExpect(status().isOk()));
        List<String> fields = new ArrayList<>();
        open.fieldNames().forEachRemaining(fields::add);
        // userId, username, relation, requestId phục vụ định danh và nút kết bạn; không có email hay bài Writing
        assertThat(fields).containsExactlyInAnyOrder("userId", "fullName", "username", "avatarUrl", "cefrLevel",
                "currentStreak", "featuredBadges", "relation", "requestId");
        assertThat(open.get("featuredBadges")).hasSize(3);
    }

    // ------------------------------------------------------------------ Friends

    @Test
    @DisplayName("TC-FRD-01, 02 / BR-31, UC-05 E1: tìm theo một phần tên và đúng username, ẩn người bị chặn; mời sai bị từ chối")
    void searchAndInvalidRequests() throws Exception {
        UUID minh = user("Minh Khoa " + tag, "minh" + tag);
        UUID blocked = user("Minh Chan " + tag, "chan" + tag);
        call(learner, post("/v1/users/" + blocked + "/block")).andExpect(status().isNoContent());
        call(learner, get("/v1/friends/search").param("q", "Khoa " + tag))
                .andExpect(jsonPath("$.items[*].userId", containsInAnyOrder(minh.toString())));
        call(learner, get("/v1/friends/search").param("q", "minh" + tag))
                .andExpect(jsonPath("$.items[*].userId", containsInAnyOrder(minh.toString())));
        call(learner, get("/v1/friends/search").param("q", "chan" + tag))
                .andExpect(jsonPath("$.items.length()").value(0));
        call(blocked, get("/v1/friends/search").param("q", "lan" + tag))
                .andExpect(jsonPath("$.items.length()").value(0));

        json(learner, post("/v1/friends/requests"), "{\"userId\":\"" + learner + "\"}")
                .andExpect(status().is4xxClientError());
        request(learner, minh);
        json(learner, post("/v1/friends/requests"), "{\"userId\":\"" + minh + "\"}").andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("REQUEST_PENDING"));
        assertThat(jdbc.queryForObject("SELECT count(*) FROM friendship WHERE user_id = ?", Integer.class, learner))
                .isEqualTo(1);
    }

    @Test
    @DisplayName("TC-FRD-03, 05: chấp nhận thì hiện trên bảng Bạn bè của nhau; huỷ kết bạn thì gỡ hai phía, không thông báo")
    void acceptShowsBothOnFriendsLeaderboardThenUnfriend() throws Exception {
        UUID friend = user("Friend " + tag, "fr" + tag);
        session(learner, SessionSource.DAILY, 3);
        session(friend, SessionSource.DAILY, 4);
        respond(friend, request(learner, friend), "accept");
        leaderboard.recompute();
        for (UUID u : List.of(learner, friend)) {
            call(u, get("/v1/leaderboard").param("scope", "friends").param("period", "weekly"))
                    .andExpect(jsonPath("$.entries[*].userId", containsInAnyOrder(learner.toString(), friend.toString())));
        }
        int before = notifications(friend);
        call(learner, delete("/v1/friends/" + friend)).andExpect(status().isNoContent());
        for (UUID u : List.of(learner, friend)) {
            call(u, get("/v1/friends")).andExpect(jsonPath("$.items.length()").value(0));
        }
        assertThat(notifications(friend)).isEqualTo(before);
    }

    @Test
    @DisplayName("TC-FRD-04: từ chối lời mời thì lời mời mất, người gửi không nhận thông báo")
    void rejectRemovesRequestSilently() throws Exception {
        UUID other = user("Other " + tag, "ot" + tag);
        respond(other, request(learner, other), "reject");
        call(other, get("/v1/friends/requests")).andExpect(jsonPath("$.incoming.length()").value(0));
        call(learner, get("/v1/friends")).andExpect(jsonPath("$.items.length()").value(0));
        assertThat(notifications(learner)).isZero();
    }

    @Test
    @DisplayName("TC-FRD-07 / UC-26: báo cáo với cả năm lý do, Admin thấy ở tab User")
    void reportWithEachReasonIsVisibleToAdmin() throws Exception {
        UUID admin = user("Admin " + tag, "ad" + tag);
        jdbc.update("UPDATE users SET role = 'admin' WHERE user_id = ?", admin);
        JsonNode reasons = read(call(learner, get("/v1/reports/reasons")).andExpect(status().isOk())).get("items");
        assertThat(reasons).hasSize(5);
        int i = 0;
        for (JsonNode reason : reasons) {
            UUID target = user("Target " + i + " " + tag, "t" + i++ + tag);
            UUID report = UUID.randomUUID();
            json(learner, post("/v1/reports"), "{\"reportId\":\"" + report + "\",\"userId\":\"" + target
                    + "\",\"reason\":\"" + reason.get("code").asText() + "\",\"note\":\"ghi chú\"}")
                    .andExpect(status().isOk());
            call(admin, get("/v1/admin/reports").param("status", "open").param("reason", reason.get("code").asText())
                    .param("limit", "100")).andExpect(status().isOk())
                    .andExpect(jsonPath("$.items[*].reportId", hasItem(report.toString())));
        }
    }

    // ------------------------------------------------------------------ Weekly Challenge

    @Test
    @DisplayName("TC-WK-02, 04: bộ Weekly 25–40 câu từ thẻ đến hạn; hoàn thành thì cập nhật SM-2 và streak")
    void weeklySizeAndCompletion() throws Exception {
        clock.set(vn("2026-12-06T10:00:00")); // Chủ nhật
        UUID topic = LearningContentFixture.publishedTopic(jdbc, LEVEL, 30);
        pool(topic, 30);
        JsonNode weekly = read(call(learner, get("/v1/challenge/weekly")).andExpect(status().isOk()));
        assertThat(weekly.get("type").asText()).isEqualTo("weekly");
        assertThat(weekly.get("items").size()).isBetween(25, 40);
        weekly.get("items").forEach(i -> assertThat(i.get("source").asText()).isEqualTo("due_review"));
        completeChallenge(weekly).andExpect(status().isOk()).andExpect(jsonPath("$.starsEarned").value(6))
                .andExpect(jsonPath("$.currentStreak").value(1));
        assertThat(jdbc.queryForObject("SELECT count(*) FROM review_card WHERE user_id = ? AND last_reviewed_at IS NOT NULL "
                + "AND interval_days >= 1 AND repetition_count >= 1 AND next_review_date > DATE '2026-12-06'",
                Integer.class, learner)).isGreaterThanOrEqualTo(25);
    }

    @Test
    @DisplayName("TC-WK-03 / BR-17: 100%, 99%, 80%, 79% được 6, 4, 4, 3 sao")
    void weeklyStarBoundaries() {
        List<double[]> bands = List.of(new double[] {100, 5}, new double[] {80, 4}, new double[] {60, 3},
                new double[] {40, 2}, new double[] {20, 1});
        assertThat(List.of(100, 99, 80, 79).stream()
                .map(c -> ChallengePolicy.stars(ChallengeType.WEEKLY, c, 100, bands, true)).toList())
                .containsExactly(6, 4, 4, 3);
    }

    // ------------------------------------------------------------------ Listening

    @Test
    @DisplayName("TC-LS-05 / BR-16, BR-36: 80% được 4 sao, làm lại 100% cộng 1, làm lại 60% cộng 0")
    void listeningReplayAddsOnlyImprovement() throws Exception {
        UUID clip = clip(5);
        listen(clip, 4).andExpect(jsonPath("$.stars").value(4)).andExpect(jsonPath("$.starsAdded").value(4));
        listen(clip, 5).andExpect(jsonPath("$.stars").value(5)).andExpect(jsonPath("$.starsAdded").value(1));
        listen(clip, 3).andExpect(jsonPath("$.stars").value(3)).andExpect(jsonPath("$.starsAdded").value(0));
        assertThat(starTotal()).isEqualTo(5);
    }

    // ------------------------------------------------------------------ Settings

    @Test
    @DisplayName("TC-SET-05 / UC-31: báo sự cố 1.000 ký tự được nhận, 1.001 bị từ chối, không bắt buộc ảnh")
    void problemReportLengthBoundary() throws Exception {
        report("x".repeat(1000)).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("open"));
        report("x".repeat(1001)).andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.details[0].field").value("message"));
    }

    // ------------------------------------------------------------------ Gamification

    @Test
    @DisplayName("TC-GM-04 / BR-11: Lesson 23:59 ngày N và Listening 00:01 ngày N+1 đều tăng streak")
    void streakAcrossLocalMidnight() throws Exception {
        UUID lesson = lesson();
        UUID clip = clip(5);
        clock.set(vn("2026-12-02T23:59:00"));
        completeLesson(lesson);
        streak().andExpect(jsonPath("$.currentStreak").value(1));
        clock.set(vn("2026-12-03T00:01:00"));
        listen(clip, 5).andExpect(status().isOk());
        streak().andExpect(jsonPath("$.currentStreak").value(2)).andExpect(jsonPath("$.activeToday").value(true));
    }

    @Test
    @DisplayName("TC-GM-05 / BR-11: Daily, Weekly, Writing đã chấm tăng streak; lưu nháp Writing thì không")
    void onlyCompletedSessionsCountForStreak() throws Exception {
        UUID topic = LearningContentFixture.publishedTopic(jdbc, LEVEL, 30);
        clock.set(vn("2026-12-05T10:00:00")); // Thứ Bảy
        pool(topic, 30);
        completeChallenge(read(call(learner, get("/v1/challenge/daily")).andExpect(status().isOk())))
                .andExpect(jsonPath("$.currentStreak").value(1));
        clock.set(vn("2026-12-06T10:00:00"));
        completeChallenge(read(call(learner, get("/v1/challenge/weekly")).andExpect(status().isOk())))
                .andExpect(jsonPath("$.type").value("weekly")).andExpect(jsonPath("$.currentStreak").value(2));
        clock.set(vn("2026-12-07T10:00:00"));
        writingEvents.writingGraded(new WritingGraded(UUID.randomUUID(), learner, 3, clock.now()));
        streak().andExpect(jsonPath("$.currentStreak").value(3));
        clock.set(vn("2026-12-08T10:00:00"));
        json(learner, post("/v1/practice/writing/drafts"), "{\"draftId\":\"" + UUID.randomUUID()
                + "\",\"promptSource\":\"freeform\",\"text\":\"a short draft\"}").andExpect(status().isCreated());
        streak().andExpect(jsonPath("$.currentStreak").value(3)).andExpect(jsonPath("$.activeToday").value(false));
    }

    @Test
    @DisplayName("TC-GM-06, 07 / BR-27: khôi phục trước 23:59 hôm sau thì chuỗi tiếp tục; 00:00 ngày kế nữa bị từ chối")
    void restoreDeadline() throws Exception {
        UUID lesson = lesson();
        clock.set(vn("2026-12-07T10:00:00"));
        completeLesson(lesson);
        clock.set(vn("2026-12-09T23:58:00")); // lỡ 08/12
        call(learner, post("/v1/streak/restore")).andExpect(status().isOk())
                .andExpect(jsonPath("$.currentStreak").value(1));
        call(learner, get("/v1/streak/history").param("month", "2026-12"))
                .andExpect(jsonPath("$.days[1].date").value("2026-12-08"))
                .andExpect(jsonPath("$.days[1].kind").value("restored"));
        completeLesson(lesson);
        streak().andExpect(jsonPath("$.currentStreak").value(2));

        clock.set(vn("2026-12-12T00:00:00")); // lỡ 10/12, hạn là hết 11/12
        call(learner, post("/v1/streak/restore")).andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("STREAK_RESTORE_NOT_AVAILABLE"));
        streak().andExpect(jsonPath("$.currentStreak").value(0));
    }

    @Test
    @DisplayName("TC-GM-08 / BR-27: lần khôi phục thứ 4 trong tháng 11 bị từ chối, ngày 01/12 được lại")
    void fourthRestoreInAMonth() throws Exception {
        study("2026-11-01");
        for (String day : List.of("2026-11-03", "2026-11-05", "2026-11-07")) {
            clock.set(vn(day + "T10:00:00"));
            call(learner, post("/v1/streak/restore")).andExpect(status().isOk());
            study(day);
        }
        clock.set(vn("2026-11-09T10:00:00"));
        call(learner, post("/v1/streak/restore")).andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("STREAK_RESTORE_LIMIT_REACHED"));
        study("2026-11-29");
        clock.set(vn("2026-12-01T10:00:00"));
        call(learner, post("/v1/streak/restore")).andExpect(status().isOk())
                .andExpect(jsonPath("$.restore.restoresUsed").value(1));
    }

    @Test
    @DisplayName("TC-GM-09 / UC-13 E1: lỡ hai ngày thì không mời khôi phục, streak 0")
    void twoMissedDaysOfferNoRestore() throws Exception {
        study("2026-12-07");
        clock.set(vn("2026-12-10T10:00:00"));
        streak().andExpect(jsonPath("$.currentStreak").value(0))
                .andExpect(jsonPath("$.restore.available").value(false));
    }

    @Test
    @DisplayName("TC-GM-10 / UC-13: đạt ngưỡng cấp 1 của bảy nhóm huy hiệu thì được trao và có thông báo trong app")
    void tierOneOfSevenBadgeGroups() throws Exception {
        UUID lesson = lesson();
        for (String day : List.of("2026-12-07", "2026-12-08", "2026-12-09")) {
            clock.set(vn(day + "T10:00:00"));
            completeLesson(lesson);
        }
        for (int i = 0; i < 10; i++) {
            sessions.record(new Command(learner, SessionSource.LISTENING, UUID.randomUUID(), 1, 1, clock.now(),
                    UUID.randomUUID()));
        }
        writingEvents.writingGraded(new WritingGraded(UUID.randomUUID(), learner, 1, clock.now()));
        achievements.wordsMasteredChanged(learner, () -> 50);
        achievements.finalTestPassed(learner, UUID.randomUUID(), clock.now());
        achievements.friendsCountChanged(learner, () -> 1);

        assertThat(jdbc.queryForList("SELECT b.category FROM user_badge ub JOIN badge b USING (badge_id) "
                + "WHERE ub.user_id = ? AND b.tier = 1", String.class, learner)).containsExactlyInAnyOrder(
                "first_steps", "streak", "vocabulary", "topic", "writing", "listening", "social");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM notification WHERE user_id = ? AND type = 'badge_earned'",
                Integer.class, learner)).isEqualTo(7);
    }

    @Test
    @DisplayName("TC-GM-11 / AS-14: chỉ thẻ review và mastered tính là từ đã học")
    void onlyReviewAndMasteredCountAsLearned() {
        UUID topic = LearningContentFixture.publishedTopic(jdbc, LEVEL, 5);
        List<UUID> vocab = vocab(topic);
        List<String> states = List.of("new", "learning", "review", "lapsed", "mastered");
        for (int i = 0; i < states.size(); i++) {
            jdbc.update("INSERT INTO review_card (user_id, vocab_id, in_pool, status) VALUES (?, ?, true, ?)", learner,
                    vocab.get(i), states.get(i));
        }
        assertThat(reviewCards.countLearned(learner)).isEqualTo(2);
    }

    // ------------------------------------------------------------------ helpers

    /** Giờ Việt Nam. */
    static Instant vn(String local) {
        return Instant.parse(local + "Z").minus(Duration.ofHours(7));
    }

    UUID user(String fullName, String username) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO auth.users (id, email) VALUES (?, ?)", id, "lab1-" + id + "@example.test");
        jdbc.update("UPDATE users SET status = 'active', cefr_level = ?, timezone = 'Asia/Ho_Chi_Minh', full_name = ?, "
                + "username = ? WHERE user_id = ?", LEVEL, fullName, username, id);
        return id;
    }

    ResultActions call(UUID as, MockHttpServletRequestBuilder r) throws Exception {
        return mvc.perform(r.with(jwt().jwt(j -> j.subject(as.toString()))));
    }

    ResultActions json(UUID as, MockHttpServletRequestBuilder r, String body) throws Exception {
        return call(as, r.contentType(MediaType.APPLICATION_JSON).content(body));
    }

    static JsonNode read(ResultActions r) throws Exception {
        return JSON.readTree(r.andReturn().getResponse().getContentAsString());
    }

    ResultActions avatar(String name, String type, byte[] content) throws Exception {
        return mvc.perform(multipart("/v1/account/avatar").file(new MockMultipartFile("file", name, type, content))
                .with(jwt().jwt(j -> j.subject(learner.toString()))));
    }

    /** Ảnh 1000×1000 thật, đệm byte 0 ở cuối cho đủ {@code size}. */
    static byte[] image(String format, int size) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(1000, 1000, BufferedImage.TYPE_INT_RGB), format, out);
        return size == 0 ? out.toByteArray() : Arrays.copyOf(out.toByteArray(), size);
    }

    UUID request(UUID from, UUID to) throws Exception {
        return UUID.fromString(read(json(from, post("/v1/friends/requests"), "{\"userId\":\"" + to + "\"}")
                .andExpect(status().isOk())).get("requestId").asText());
    }

    void respond(UUID as, UUID requestId, String action) throws Exception {
        json(as, post("/v1/friends/requests/" + requestId + "/respond"), "{\"action\":\"" + action + "\"}")
                .andExpect(status().isOk());
    }

    int notifications(UUID user) {
        return jdbc.queryForObject("SELECT count(*) FROM notification WHERE user_id = ?", Integer.class, user);
    }

    void session(UUID user, SessionSource source, int stars) {
        sessions.record(new Command(user, source, UUID.randomUUID(), stars, 0, clock.now(), null));
    }

    void study(String day) {
        clock.set(vn(day + "T10:00:00"));
        session(learner, SessionSource.DAILY, 3);
    }

    ResultActions streak() throws Exception {
        return call(learner, get("/v1/streak")).andExpect(status().isOk());
    }

    int starTotal() {
        return jdbc.queryForObject("SELECT star_total FROM user_stats WHERE user_id = ?", Integer.class, learner);
    }

    ResultActions report(String message) throws Exception {
        return json(learner, post("/v1/app-reports"), "{\"reportId\":\"" + UUID.randomUUID()
                + "\",\"category\":\"bug\",\"message\":\"" + message + "\",\"source\":\"settings\"}");
    }

    List<UUID> vocab(UUID topic) {
        return jdbc.queryForList("SELECT lv.vocab_id FROM lesson_vocab lv JOIN lesson l USING (lesson_id) "
                + "WHERE l.topic_id = ? ORDER BY lv.vocab_id", UUID.class, topic);
    }

    void pool(UUID topic, int count) {
        vocab(topic).stream().limit(count).forEach(v -> jdbc.update("INSERT INTO review_card (user_id, vocab_id, in_pool, "
                + "next_review_date, status) VALUES (?, ?, true, DATE '2026-12-01', 'review')", learner, v));
    }

    ResultActions completeChallenge(JsonNode challenge) throws Exception {
        var body = JSON.createObjectNode();
        var answers = body.putArray("answers");
        challenge.get("items").forEach(i -> answers.addObject().put("itemId", i.get("itemId").asText())
                .put("answer", i.get("correctAnswer").asText()));
        return json(learner, post("/v1/challenge/" + challenge.get("sessionId").asText() + "/complete"), body.toString());
    }

    /** Lesson đầu của một Topic mới, mở sẵn cho learner. */
    UUID lesson() {
        UUID topic = LearningContentFixture.publishedTopic(jdbc, LEVEL, 5);
        jdbc.update("INSERT INTO topic_progress (user_id, topic_id, status) VALUES (?, ?, 'available')", learner, topic);
        return jdbc.queryForObject("SELECT lesson_id FROM lesson WHERE topic_id = ?", UUID.class, topic);
    }

    void completeLesson(UUID lesson) throws Exception {
        JsonNode content = read(call(learner, get("/v1/lessons/" + lesson)).andExpect(status().isOk()));
        var body = JSON.createObjectNode().put("sessionId", UUID.randomUUID().toString());
        var answers = body.putArray("answers");
        for (JsonNode item : content.get("items")) {
            if ("question".equals(item.get("kind").asText())) {
                JsonNode q = item.get("question");
                answers.addObject().put("questionId", q.get("questionId").asText())
                        .put("answer", q.get("correctAnswer").asText()).put("attemptNo", 1);
            }
        }
        json(learner, post("/v1/lessons/" + lesson + "/complete"), body.toString()).andExpect(status().isOk());
    }

    UUID clip(int questions) {
        UUID clip = jdbc.queryForObject("INSERT INTO listening_clip (topic, title, cefr_level, order_index, audio_url, "
                + "transcript) VALUES (?, 'Lab1', ?, 1, 'a.wav', '[{\"speaker\":\"A\",\"en\":\"Hi\",\"vi\":\"Chào\"}]') "
                + "RETURNING clip_id", UUID.class, "Lab1-" + UUID.randomUUID().toString().substring(0, 8), LEVEL);
        for (int i = 0; i < questions; i++) {
            jdbc.update("INSERT INTO question_bank (clip_id, question_text, question_type, question_purpose, payload, "
                    + "topic, cefr_level, created_by) VALUES (?, ?, 'mcq', 'listening', CAST(? AS jsonb), 'Lab1', ?, ?)",
                    clip, "Q" + i, "{\"options\":[\"a\",\"b\",\"c\",\"d\"],\"answer\":\"A\",\"explanation\":\"e\"}", LEVEL,
                    learner);
        }
        return clip;
    }

    ResultActions listen(UUID clip, int correct) throws Exception {
        List<UUID> questions = jdbc.queryForList("SELECT question_id FROM question_bank WHERE clip_id = ?", UUID.class,
                clip);
        var body = JSON.createObjectNode().put("sessionId", UUID.randomUUID().toString()).put("clipId", clip.toString());
        var answers = body.putArray("answers");
        for (int i = 0; i < questions.size(); i++) {
            answers.addObject().put("questionId", questions.get(i).toString()).put("selectedAnswer", i < correct ? "A" : "B");
        }
        return json(learner, post("/v1/practice/listening/sessions"), body.toString()).andExpect(status().isOk());
    }
}
