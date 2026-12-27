// Init script: áp plugin PIT mà không sửa backend/build.gradle.kts.
// Dùng: gradlew pitest -I ../research/scripts/pitest.gradle.kts
// Phiên bản plugin đổi bằng -PpitestPluginVersion=...
initscript {
    repositories { gradlePluginPortal(); mavenCentral() }
    val v = (gradle.startParameter.projectProperties["pitestPluginVersion"] ?: "1.19.0-rc.3")
    dependencies { classpath("info.solidsoft.gradle.pitest:gradle-pitest-plugin:$v") }
}

allprojects {
    pluginManager.withPlugin("java") {
        apply<info.solidsoft.gradle.pitest.PitestPlugin>()
        afterEvaluate {
            extensions.configure<info.solidsoft.gradle.pitest.PitestPluginExtension> {
                junit5PluginVersion.set("1.2.1")
                targetClasses.set(listOf(
                    "com.pela.identity.domain.LockoutPolicy",
                    "com.pela.identity.application.usecase.AccountStanding",
                    "com.pela.rag.application.usecase.DuplicatePromptService",
                    "com.pela.rag.application.usecase.PromptEmbeddingService",
                    "com.pela.writing.application.usecase.WritingGradingService"
                ))
                targetTests.set(listOf(
                    "com.pela.identity.domain.*", "com.pela.identity.application.*",
                    "com.pela.rag.application.*", "com.pela.writing.application.*"
                ))
                excludedTestClasses.set(listOf("*IT", "*IT$*", "*ArchitectureTest", "*EvaluationTest"))
                threads.set(4)
                timeoutConstInMillis.set(10000)
                outputFormats.set(listOf("XML", "HTML"))
                timestampedReports.set(false)
                val agent = configurations.findByName("mockitoAgent")
                if (agent != null) jvmArgs.set(listOf("-javaagent:${agent.asPath}"))
            }
        }
    }
}
