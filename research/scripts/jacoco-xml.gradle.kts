// Init script để bật JaCoCo XML output mà không sửa build.gradle.kts
// Dùng: gradlew jacocoTestReport -I research/scripts/jacoco-xml.gradle.kts
allprojects {
    tasks.withType<JacocoReport> {
        reports {
            xml.required.set(true)
            xml.outputLocation.set(layout.buildDirectory.file("reports/jacoco/test/jacocoTestReport.xml"))
        }
    }
}
