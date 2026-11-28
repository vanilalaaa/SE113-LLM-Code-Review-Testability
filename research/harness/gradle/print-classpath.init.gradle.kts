// Init script: in testRuntimeClasspath ra file, để chạy PIT bằng command line
// mà không sửa backend/build.gradle.kts.
// Dùng: ./gradlew -q -I <file này> printTestClasspath -PcpOut=<đường dẫn>
allprojects {
    pluginManager.withPlugin("java") {
        tasks.register("printTestClasspath") {
            dependsOn("testClasses")
            val out = file(findProperty("cpOut") as String? ?: "build/test-classpath.txt")
            val cp = project.extensions.getByType(SourceSetContainer::class.java).getByName("test").runtimeClasspath
            doLast {
                out.parentFile.mkdirs()
                out.writeText(cp.files.joinToString(File.pathSeparator))
            }
        }
    }
}
