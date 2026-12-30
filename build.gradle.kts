plugins {
    // this is necessary to avoid the plugins to be loaded multiple times
    // in each subproject's classloader
    alias(libs.plugins.androidApplication) apply false
    alias(libs.plugins.androidMultiplatformLibrary) apply false
    alias(libs.plugins.composeMultiplatform) apply false
    alias(libs.plugins.composeCompiler) apply false
    alias(libs.plugins.kotlinMultiplatform) apply false
    alias(libs.plugins.kotlin.serialization) apply false
    alias(libs.plugins.metro) apply false
    alias(libs.plugins.sqlDelight) apply false
}

// Randomness rule (M2, ADR-004): every random byte of the app comes from RandomBytes, which is the platform
// CSPRNG. kotlin.random, java.util.Random, ThreadLocalRandom and Math.random are banned in production sources,
// in particular :core:crypto and ID generation. Test source sets and :core:testing (seeded simulations) are exempt.
abstract class CheckNoKotlinRandom : DefaultTask() {
    @get:InputFiles @get:PathSensitive(PathSensitivity.RELATIVE) abstract val sources: ConfigurableFileCollection
    @get:Internal abstract val root: DirectoryProperty

    @TaskAction
    fun check() {
        val banned = Regex("""\bkotlin\.random\b|\bjava\.util\.Random\b|\bThreadLocalRandom\b|\bMath\.random\s*\(""")
        val base = root.get().asFile
        val hits =
            sources.files.sorted().flatMap { file ->
                file.readLines().mapIndexedNotNull { i, line ->
                    if (banned.containsMatchIn(line)) "${file.relativeTo(base)}:${i + 1}: ${line.trim()}" else null
                }
            }
        if (hits.isNotEmpty()) {
            throw GradleException(
                "Use RandomBytes (CSPRNG) instead of these random sources:\n" + hits.joinToString("\n"),
            )
        }
        logger.lifecycle("No banned random source in ${sources.files.size} production files")
    }
}

tasks.register<CheckNoKotlinRandom>("checkNoKotlinRandom") {
    group = "verification"
    description = "Fails if production code uses kotlin.random or another non-cryptographic random source."
    root = layout.projectDirectory
    sources.from(
        listOf("core", "feature", "shared", "app").map { dir ->
            fileTree(dir) {
                include("**/src/**/*.kt", "**/src/**/*.swift")
                exclude("**/build/**", "testing/**")
                // Test source sets: commonTest, androidHostTest, iosTest, test, androidTest, ...
                exclude("**/src/*Test/**", "**/src/test/**", "**/src/*test*/**")
            }
        },
    )
}
