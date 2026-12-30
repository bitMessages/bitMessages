import java.security.MessageDigest
import org.gradle.kotlin.dsl.support.serviceOf
import org.jetbrains.kotlin.gradle.plugin.mpp.KotlinNativeTarget
import org.jetbrains.kotlin.konan.target.KonanTarget

plugins {
    alias(libs.plugins.local.kotlin.multiplatform)
    alias(libs.plugins.local.sqlDelight)
    alias(libs.plugins.metro)
}

kotlin {
    // The only SQLite on Apple targets is SQLCipher, compiled here from src/nativeInterop/sqlcipher (ADR-006). It goes
    // into the klib, so everything
    // that depends on this module links it, and nothing may link the system's libsqlite3 beside it.
    targets.withType<KotlinNativeTarget>().configureEach {
        val target = name
        val apple = AppleTarget.of(konanTarget)
        val compile =
            tasks.register<CompileSqlCipher>("compileSqlCipher${target.replaceFirstChar(Char::uppercase)}") {
                source = layout.projectDirectory.dir("src/nativeInterop/sqlcipher")
                version = libs.versions.sqlcipher
                flags = SQLCIPHER_FLAGS
                sdk = apple.sdk
                triple = apple.triple
                toolchain =
                    providers
                        .exec { commandLine("xcrun", "--sdk", apple.sdk, "clang", "--version") }
                        .standardOutput
                        .asText
                library = layout.buildDirectory.file("sqlcipher/$target/libsqlcipher.a")
            }
        binaries.configureEach {
            linkTaskProvider.configure {
                val check = layout.projectDirectory.file("check-no-system-sqlite.sh").asFile.path
                val linked = outputFile
                val exec = serviceOf<ExecOperations>()
                doLast { exec.exec { commandLine(check, linked.get().path) } }
            }
        }
        compilations.named("main") {
            cinterops.register("sqlcipher") {
                definitionFile = layout.projectDirectory.file("src/nativeInterop/cinterop/sqlcipher.def")
                extraOpts("-libraryPath", layout.buildDirectory.dir("sqlcipher/$target").get().asFile.path)
                tasks.named(interopProcessingTaskName) {
                    dependsOn(compile)
                    inputs.file(compile.flatMap { it.library }).withPathSensitivity(PathSensitivity.NONE)
                }
            }
        }
    }
    sourceSets {
        commonMain.dependencies {
            implementation(projects.core.common)
        }
        androidMain.dependencies {
            implementation(libs.sqlcipher.android)
        }
    }
}

sqldelight {
    databases {
        create("AppDatabase") {
            packageName.set("${providers.gradleProperty("app.basePackage").get()}.database")
            schemaOutputDirectory.set(file("src/commonMain/sqldelight/databases"))
        }
    }
}

/**
 * What SQLCipher is compiled with. The first six are asked for by its README and by the checks at the top of its
 * source.
 */
val SQLCIPHER_FLAGS =
    listOf(
        // The encryption itself; without it this would be plain SQLite.
        "-DSQLITE_HAS_CODEC",
        // CommonCrypto of the system does the cryptography: no OpenSSL to ship and to update.
        "-DSQLCIPHER_CRYPTO_CC",
        // Sets up the provider and the memory for keys. MUTEXED does it under SQLite's own lock, so two first
        // connections cannot race
        // (since 4.21); the plain one must be there too.
        "-DSQLITE_EXTRA_INIT_MUTEXED=sqlcipher_extra_init",
        "-DSQLITE_EXTRA_INIT=sqlcipher_extra_init",
        "-DSQLITE_EXTRA_SHUTDOWN=sqlcipher_extra_shutdown",
        // Temporary tables and sorts stay in memory: a temporary file would hold rows in the clear.
        "-DSQLITE_TEMP_STORE=2",
        // A new file can give space back, when somebody asks (PRAGMA incremental_vacuum). Only a file without a table
        // can still choose this, so it is the
        // default of the library and comes before everything the driver does. Android: AutoVacuum in
        // AndroidDatabaseDriverFactory.kt.
        "-DSQLITE_DEFAULT_AUTOVACUUM=2",
        // As Apple builds its own: a checkpoint has the drive write app.db (F_FULLFSYNC) before the WAL starts anew. A
        // plain fsync does not order the writes
        // in the drive, and one page torn by a power loss fails its HMAC, so that nobody could open the file any more.
        "-DSQLITE_DEFAULT_CKPTFULLFSYNC=1",
        // Serialized. The connections of the driver's pool are used from several threads.
        "-DSQLITE_THREADSAFE=1",
        // SQLCipher would write its warnings to the console of the phone. What is worth a line, the app logs itself, by
        // code.
        "-DSQLCIPHER_OMIT_DEFAULT_LOGGING",
        // No code from a file: nothing needs it, and an injected statement could not use it either.
        "-DSQLITE_OMIT_LOAD_EXTENSION",
        // POSIX locks only. The other styles are for network volumes of macOS, and need a function that iOS does not
        // have.
        "-DSQLITE_ENABLE_LOCKING_STYLE=0",
        // The source says at each compile that it does without a function that only those styles use.
        "-Wno-#warnings",
        // SQLite's own advice for its amalgamation; the rest of what it can do is off, our SQL needs no FTS, R-Tree or
        // session.
        "-O2",
    )

/** The deployment target is the one of the app (app/iosApp, IPHONEOS_DEPLOYMENT_TARGET). */
class AppleTarget(val sdk: String, val triple: String) {
    companion object {
        private const val IOS = "18.5"
        private const val MACOS = "15.0"

        fun of(target: KonanTarget) =
            when (target) {
                KonanTarget.IOS_ARM64 -> AppleTarget("iphoneos", "arm64-apple-ios$IOS")
                KonanTarget.IOS_SIMULATOR_ARM64 -> AppleTarget("iphonesimulator", "arm64-apple-ios$IOS-simulator")
                KonanTarget.MACOS_ARM64 -> AppleTarget("macosx", "arm64-apple-macos$MACOS")
                else -> error("SQLCipher is not set up for $target")
            }
    }
}

/**
 * sqlite3.c -> libsqlcipher.a with the clang of Xcode. The source is compared with SHA256SUMS first: nobody reads 10 MB
 * of C in a diff.
 */
@CacheableTask
abstract class CompileSqlCipher @Inject constructor(private val exec: ExecOperations) : DefaultTask() {
    @get:InputDirectory @get:PathSensitive(PathSensitivity.RELATIVE) abstract val source: DirectoryProperty

    /** Of the Android library: one SQLCipher on both platforms. */
    @get:Input abstract val version: Property<String>

    @get:Input abstract val flags: ListProperty<String>

    @get:Input abstract val sdk: Property<String>

    @get:Input abstract val triple: Property<String>

    /** Another clang makes another library. */
    @get:Input abstract val toolchain: Property<String>

    @get:OutputFile abstract val library: RegularFileProperty

    @TaskAction
    fun compile() {
        val folder = source.get().asFile
        val inSource = folder.resolve("VERSION").readText().trim()
        check(inSource == version.get()) { "SQLCipher is $inSource for Apple and ${version.get()} for Android" }
        val sums =
            folder.resolve("SHA256SUMS").readLines().associate { it.substringAfter("  ") to it.substringBefore("  ") }
        for (name in listOf("sqlite3.c", "sqlite3.h")) {
            val sum =
                MessageDigest.getInstance("SHA-256").digest(folder.resolve(name).readBytes()).joinToString("") {
                    "%02x".format(it)
                }
            check(sum == sums[name]) { "$name is not what SHA256SUMS says: make it again with update.sh" }
        }
        val archive = library.get().asFile
        val objectFile = temporaryDir.resolve("sqlite3.o")
        exec.exec {
            commandLine(
                listOf("xcrun", "--sdk", sdk.get(), "clang", "-target", triple.get()) +
                    flags.get() +
                    listOf("-c", folder.resolve("sqlite3.c").path, "-o", objectFile.path),
            )
        }
        archive.delete()
        exec.exec {
            commandLine("xcrun", "--sdk", sdk.get(), "libtool", "-static", "-D", "-o", archive.path, objectFile.path)
        }
    }
}
