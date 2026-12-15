import java.io.IOException
import java.security.KeyStore
import java.time.LocalDate

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
    alias(libs.plugins.room)
    alias(libs.plugins.ktlint)
    alias(libs.plugins.detekt)
    alias(libs.plugins.baselineprofile)
}

/** Today, asked for through a value source so the configuration cache cannot serve yesterday's date. */
abstract class BuildDate : ValueSource<String, ValueSourceParameters.None> {
    override fun obtain(): String = LocalDate.now().toString()
}

// CalVer from the build date; versionCode is the same date, so one release a day at most.
val buildDate: LocalDate = LocalDate.parse(providers.of(BuildDate::class.java) {}.get())

android {
    namespace = "dev.loklifay.kitsu"
    compileSdk {
        version = release(37) { minorApiLevel = 1 }
    }

    // Gradle properties first, then the git-ignored root `.env`; with neither, `release` builds unsigned.
    val dotEnv = providers.fileContents(rootProject.layout.projectDirectory.file(".env")).asText.orNull
        ?.removePrefix("\uFEFF")
        ?.lines()
        ?.map { it.trim().removePrefix("export ") }
        ?.filter { '=' in it && !it.startsWith("#") }
        ?.associate { it.substringBefore('=').trim() to it.substringAfter('=').trim().removeSurrounding("\"") }
        .orEmpty()
    fun signingValue(name: String): String? =
        providers.gradleProperty("KITSU_RELEASE_$name").orNull ?: dotEnv["KITSU_RELEASE_$name"]

    fun onlyKeyAlias(keystore: File, password: String): String? {
        if (!keystore.exists()) return null
        val keyStore = KeyStore.getInstance("PKCS12")
        try {
            keystore.inputStream().use { keyStore.load(it, password.toCharArray()) }
        } catch (e: IOException) {
            logger.warn("Cannot open $keystore to find its key alias: ${e.message}")
            return null
        }
        val aliases = keyStore.aliases().toList().filter(keyStore::isKeyEntry)
        if (aliases.size != 1) logger.warn("$keystore holds ${aliases.size} keys; set KITSU_RELEASE_KEY_ALIAS")
        return aliases.singleOrNull()
    }

    // PKCS12 defaults: one password for the store and the key, the conventional path, its only key entry.
    val releaseKeystore = rootProject.file(
        signingValue("STORE_FILE")
            ?: "${providers.systemProperty("user.home").get()}/.android/keystores/kitsu-release.p12",
    )
    val releasePassword = signingValue("STORE_PASSWORD") ?: signingValue("KEY_PASSWORD")
    // Any key or the keystore itself turns signing on, so a partial setup fails AGP's release validation.
    val signingKeys = listOf("STORE_FILE", "STORE_PASSWORD", "KEY_ALIAS", "KEY_PASSWORD")
    if (releaseKeystore.exists() || signingKeys.any { signingValue(it) != null }) {
        signingConfigs {
            create("release") {
                storeFile = releaseKeystore
                storePassword = releasePassword
                keyPassword = signingValue("KEY_PASSWORD") ?: releasePassword
                keyAlias = signingValue("KEY_ALIAS") ?: releasePassword?.let { onlyKeyAlias(releaseKeystore, it) }
            }
        }
    }

    defaultConfig {
        applicationId = "dev.loklifay.kitsu"
        minSdk = 26
        targetSdk = 36
        versionCode = buildDate.year * 10_000 + buildDate.monthValue * 100 + buildDate.dayOfMonth
        versionName = "${buildDate.year}.${buildDate.monthValue}.${buildDate.dayOfMonth}"
    }

    buildTypes {
        release {
            // Keep rules live in src/main/keepRules/: a release source set would hide them from derived variants.
            optimization {
                enable = true
            }

            // Phones only; a debug build keeps the x86 ABIs for the emulator.
            ndk {
                abiFilters += listOf("arm64-v8a", "armeabi-v7a")
            }

            signingConfig = signingConfigs.findByName("release")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    androidResources {
        // Only the app's own locales; keep in step with res/xml/locales_config.xml, the language menu and AppLanguage.
        localeFilters += listOf("en", "ru")
        // OkHttp reads its public suffix list only to parse cookies, and no client here has a CookieJar.
        // A CookieJar added later needs this line gone, or the first Set-Cookie it parses throws.
        ignoreAssetsPatterns += "!PublicSuffixDatabase.list"
    }

    testOptions {
        unitTests {
            isIncludeAndroidResources = true
            isReturnDefaultValues = true
            // Every Robolectric test keeps its application alive, which exhausts the default 512 MB.
            all { it.maxHeapSize = "2g" }
        }
    }

    packaging {
        // Compressed, the tiny .so files skip the 16 KB page padding: ~40 KB off the APK, same load cost.
        jniLibs { useLegacyPackaging = true }
        resources {
            excludes += setOf(
                "META-INF/INDEX.LIST",
                "META-INF/io.netty.versions.properties",
                "META-INF/DEPENDENCIES",
                // Read only by kotlin-reflect, which the build does not carry.
                "kotlin/**.kotlin_builtins",
            )
        }
    }
}

androidComponents {
    finalizeDsl { extension ->
        // Profile variants get their own applicationId (`connectedAndroidTest` uninstalls the tested app) and no
        // shrinking: the plugin turns it off through isMinifyEnabled, which the new DSL ignores.
        listOf("nonMinifiedRelease", "benchmarkRelease").forEach { name ->
            extension.buildTypes.findByName(name)?.applicationIdSuffix = BENCHMARK_ID_SUFFIX
        }
        extension.buildTypes.findByName("nonMinifiedRelease")?.optimization?.enable = false
    }
    // Jetpack's version stamps exist for the Layout Inspector, which only ever attaches to a debug build.
    onVariants(selector().withBuildType("release")) { variant ->
        variant.packaging.resources.excludes.add("META-INF/*.version")
    }
}

/** Keeps a profile run on its own package, away from the installed app. */
val BENCHMARK_ID_SUFFIX = ".benchmark"

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

room {
    schemaDirectory("$projectDir/schemas")
}

ktlint {
    version.set("1.8.0")
    android.set(true)
    verbose.set(true)
    filter {
        exclude("*.kts")
    }
}

detekt {
    config.setFrom("$rootDir/config/detekt/detekt.yml")
    baseline = file("$projectDir/detekt-baseline.xml")
    buildUponDefaultConfig = true
    parallel = true
}

dependencies {
    detektPlugins(libs.detekt.compose.rules)

    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.ui.graphics)
    implementation(libs.compose.material3)
    implementation(libs.lucide.icons)
    implementation(libs.compose.animation)
    implementation(libs.compose.foundation)
    implementation(libs.compose.ui.text.google.fonts)
    debugImplementation(libs.compose.ui.tooling)
    implementation(libs.compose.ui.tooling.preview)

    implementation(libs.activity.compose)
    implementation(libs.navigation.compose)
    implementation(libs.core.ktx)
    implementation(libs.lifecycle.runtime.compose)
    implementation(libs.lifecycle.viewmodel.compose)
    implementation(libs.datastore.preferences)
    implementation(libs.palette)
    implementation(libs.splashscreen)
    implementation(libs.work.runtime)
    implementation(libs.profileinstaller)

    implementation(libs.room.runtime)
    implementation(libs.room.ktx)
    implementation(libs.paging.compose)
    ksp(libs.room.compiler)

    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)
    implementation(libs.hilt.navigation.compose)
    implementation(libs.hilt.work)
    ksp(libs.hilt.work.compiler)

    implementation(libs.media3.exoplayer)
    implementation(libs.media3.session)

    implementation(libs.cast.framework)
    implementation(libs.media3.cast)
    implementation(libs.mediarouter)

    implementation(libs.coil.compose)

    implementation(libs.reorderable)

    implementation(libs.glance.appwidget)
    implementation(libs.glance.material3)

    implementation(libs.coroutines.android)
    implementation(libs.coroutines.guava)

    implementation(libs.okhttp)
    implementation(libs.retrofit)
    implementation(libs.retrofit.moshi)
    implementation(libs.moshi)
    ksp(libs.moshi.codegen)

    // kotlin-reflect and typesafe config only serve modules named in a HOCON file; both servers here
    // start from a lambda.
    listOf(
        libs.ktor.server.core,
        libs.ktor.server.cio,
        libs.ktor.server.content.negotiation,
        libs.ktor.server.partial.content,
        libs.ktor.server.compression,
        libs.ktor.serialization.json,
    ).forEach { ktor ->
        implementation(ktor) {
            exclude(group = "org.jetbrains.kotlin", module = "kotlin-reflect")
            exclude(group = "com.typesafe", module = "config")
        }
    }

    implementation(libs.zxing.core)

    implementation(libs.jaudiotagger)

    implementation(libs.serialization.json)

    testImplementation(libs.junit5)
    testRuntimeOnly(libs.junit5.launcher)
    testImplementation(libs.mockk)
    testImplementation(libs.turbine)
    testImplementation(libs.paging.testing)
    testImplementation(libs.coroutines.test)
    testImplementation(libs.sqlite.bundled.jvm)

    // Compose UI tests run on the JVM through Robolectric.
    testImplementation(platform(libs.compose.bom))
    testImplementation(libs.compose.ui.test.junit4)
    testImplementation(libs.junit4)
    testRuntimeOnly(libs.junit.vintage.engine)
    testImplementation(libs.robolectric)
    debugImplementation(libs.compose.ui.test.manifest)

    // Reads the committed app/src/release/generated/baselineProfiles/; `:app:generateBaselineProfile` renews it.
    baselineProfile(project(":baselineprofile"))
}

configurations.matching { it.name.startsWith("hiltAnnotationProcessor") }.configureEach {
    exclude(group = "com.squareup.moshi", module = "moshi-kotlin-codegen")
}

val robolectricRuntime: Configuration = configurations.create("robolectricRuntime")

dependencies {
    robolectricRuntime(libs.robolectric.android.all) { isTransitive = false }
}

tasks.withType<Test>().configureEach {
    useJUnitPlatform()
    jvmArgs("-Xshare:off")
    val androidAllJars: FileCollection = robolectricRuntime
    inputs.files(androidAllJars).withPropertyName("robolectricAndroidAll")
    jvmArgumentProviders += CommandLineArgumentProvider {
        listOf("-Drobolectric.offline=true", "-Drobolectric.dependency.dir=${androidAllJars.singleFile.parent}")
    }
}
