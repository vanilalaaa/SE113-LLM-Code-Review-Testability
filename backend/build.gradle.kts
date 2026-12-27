plugins {
    java
    jacoco
    id("org.springframework.boot") version "3.5.16"
    id("io.spring.dependency-management") version "1.1.7"
}

group = "com.pela"
version = "0.0.1-SNAPSHOT"

java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(21)
    }
}

repositories {
    mavenCentral()
}

// Mockito nạp sẵn bằng -javaagent (hướng dẫn của Mockito cho JDK 21+), không cần
// ByteBuddy tự attach bằng một tiến trình JVM phụ.
val mockitoAgent = configurations.create("mockitoAgent")

dependencies {
    implementation("org.springframework.boot:spring-boot-starter-web")
    implementation("org.springframework.boot:spring-boot-starter-security")
    implementation("org.springframework.boot:spring-boot-starter-oauth2-resource-server")
    implementation("org.springframework.boot:spring-boot-starter-jdbc")
    implementation("org.springframework.boot:spring-boot-starter-validation")
    implementation("org.springframework.boot:spring-boot-starter-mail")
    implementation("org.springframework.boot:spring-boot-starter-actuator")
    implementation("org.flywaydb:flyway-core")
    implementation("org.flywaydb:flyway-database-postgresql")
    runtimeOnly("org.postgresql:postgresql")
    // Swagger UI để xem API khi dev; tắt mặc định, chỉ bật ở profile dev (application-dev.yml).
    // Dòng 2.8.x dành cho Spring Boot 3.5; 3.x dành cho Boot 4.
    implementation("org.springdoc:springdoc-openapi-starter-webmvc-ui:2.8.17")

    testImplementation("org.springframework.boot:spring-boot-starter-test")
    testImplementation("org.springframework.security:spring-security-test")
    testImplementation("org.springframework.boot:spring-boot-testcontainers")
    testImplementation("org.testcontainers:junit-jupiter")
    testImplementation("org.testcontainers:postgresql")
    testImplementation("com.tngtech.archunit:archunit-junit5:1.5.1")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
    mockitoAgent("org.mockito:mockito-core") { isTransitive = false }
}

tasks.withType<Test> {
    useJUnitPlatform()
    maxHeapSize = "768m"
    jvmArgs("-javaagent:${mockitoAgent.asPath}")
    finalizedBy(tasks.jacocoTestReport)
}

// Test gọi dịch vụ thật (Gemini…) gắn @Tag("external"): không chạy trong ./gradlew build
tasks.test {
    useJUnitPlatform {
        excludeTags("external")
    }
}

tasks.register<Test>("externalTest") {
    description = "Chạy test gọi dịch vụ thật (@Tag(\"external\")), cần GEMINI_API_KEY"
    group = "verification"
    testClassesDirs = sourceSets.test.get().output.classesDirs
    classpath = sourceSets.test.get().runtimeClasspath
    useJUnitPlatform {
        includeTags("external")
    }
    shouldRunAfter(tasks.test)
}

// bootRun là lệnh chạy local: mặc định profile dev, đổi bằng biến SPRING_PROFILES_ACTIVE
tasks.named<org.springframework.boot.gradle.tasks.run.BootRun>("bootRun") {
    systemProperty("spring.profiles.active", System.getenv("SPRING_PROFILES_ACTIVE") ?: "dev")
}

// ---------------------------------------------------------------------------
// SE113 — tiêu chí ra về độ phủ (Test Plan §3, Test Spec §3.2)
//
//   line coverage domain + application  >= 70%   (PER-7)
//   branch coverage các lớp luật lõi    >= 85%   (SM-2, Star, streak, Final Test, placement)
//
// Ngưỡng truyền bằng property để đổi không phải sửa build file:
//   ./gradlew jacocoTestCoverageVerification -PcoverageBranchMin=0.90 -PcoverageLineMin=0.80
//
// Task này KHÔNG gắn vào `check`/`build`: nhiều lớp luật lõi còn đang viết, gắn vào sẽ làm build
// của cả nhóm đỏ. Job CI nightly là chỗ bắt ngưỡng. Khi các lớp trong coreRuleClasses đã đủ test,
// gắn lại bằng một dòng:
//   tasks.check { dependsOn(tasks.jacocoTestCoverageVerification) }
//
// MUTATION TESTING (PIT) CHƯA CÓ Ở ĐÂY — chủ: Huynh Tinh Van (Test Plan §3.1, Test Spec §3.4).
// Plugin info.solidsoft.pitest 1.19.0 được build cho Gradle 8.14.3 và làm hỏng task `test` trên
// Gradle 9.8.2 của wrapper hiện tại: NoClassDefFoundError org/junit/platform/engine/
// OutputDirectoryCreator, xảy ra trước khi test nào chạy. Ba hướng xử lý, cần nhóm chọn:
//   1. Chờ bản plugin hỗ trợ Gradle 9.
//   2. Hạ wrapper về Gradle 8.14.3 — ảnh hưởng cả nhóm, phải bàn.
//   3. Chạy PIT bằng command line (org.pitest.mutationtest.commandline.MutationCoverageReport),
//      không qua plugin Gradle. Cách này độc lập hẳn với Gradle, và giống cách harness nghiên cứu
//      đang làm trong research/harness/measure.sh.
// ---------------------------------------------------------------------------

val coverageLineMin = (findProperty("coverageLineMin") as String? ?: "0.70").toBigDecimal()
val coverageBranchMin = (findProperty("coverageBranchMin") as String? ?: "0.85").toBigDecimal()

/**
 * Các lớp luật lõi mà Test Plan đòi branch coverage >= 85%, theo bảng trong Test Spec §3.2.
 * Lớp nào chưa tồn tại thì JaCoCo bỏ qua, nên thêm sẵn ở đây là an toàn.
 * Bổ sung vào danh sách này mỗi khi một lớp luật lõi mới được merge.
 */
val coreRuleClasses = listOf(
    "com.pela.gamification.domain.StarRatingPolicy",
    "com.pela.gamification.domain.StarRatingPolicy.*",
    "com.pela.gamification.domain.StreakPolicy",
    "com.pela.*.domain.Sm2*",
    "com.pela.*.domain.ReviewCard*",
    "com.pela.*.domain.*Placement*",
    "com.pela.*.domain.*FinalTest*",
    "com.pela.*.domain.*TopicProgress*",
    "com.pela.*.domain.*ChallengeGenerator*",
)

tasks.jacocoTestReport {
    dependsOn(tasks.test)
    reports {
        // XML cho công cụ đọc máy, CSV cho script harness gom số đo, HTML để người xem và chụp ảnh
        xml.required.set(true)
        csv.required.set(true)
        html.required.set(true)
    }
}

tasks.jacocoTestCoverageVerification {
    dependsOn(tasks.jacocoTestReport)
    violationRules {
        // PER-7: line coverage của tầng domain và application.
        // Tính theo từng package nên chặt hơn mức gộp mà Test Plan nêu — package nào tụt là thấy ngay.
        rule {
            element = "PACKAGE"
            includes = listOf("com.pela.*.domain", "com.pela.*.application.*")
            limit {
                counter = "LINE"
                value = "COVEREDRATIO"
                minimum = coverageLineMin
            }
        }
        // Branch coverage của riêng các lớp luật lõi.
        rule {
            element = "CLASS"
            includes = coreRuleClasses
            limit {
                counter = "BRANCH"
                value = "COVEREDRATIO"
                minimum = coverageBranchMin
            }
        }
    }
}
