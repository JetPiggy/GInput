import java.util.Properties
import java.util.UUID
import org.gradle.api.DefaultTask
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.TaskAction

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

/** local.properties 不進版控：放 Sentry 的 DSN，也可以把網址改指測試用的伺服器。 */
val localProperties = Properties().apply {
    val file = rootProject.file("local.properties")
    if (file.isFile) file.inputStream().use(::load)
}

fun localProperty(name: String, default: String = ""): String =
    localProperties.getProperty(name)?.takeIf(String::isNotBlank) ?: default

/** keystore.properties 和 signing/ 不進版控；格式見 keystore.properties.example。 */
val releaseSigning = Properties().apply {
    val file = rootProject.file("keystore.properties")
    if (file.isFile) file.inputStream().use(::load)
}
val hasReleaseSigning = listOf("storeFile", "storePassword", "keyAlias", "keyPassword")
    .all { !releaseSigning.getProperty(it).isNullOrBlank() }

fun String.asBuildConfigString(): String =
    "\"" + replace("\\", "\\\\").replace("\"", "\\\"") + "\""

android {
    namespace = "com.jetpiggy.ginput"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.jetpiggy.ginput"
        minSdk = 28
        targetSdk = 36
        versionCode = 24
        versionName = "1.2.0"

        // 當機回報（ADR 0001）：沒有 DSN 就不啟用 Sentry。
        buildConfigField("String", "SENTRY_DSN", localProperty("SENTRY_DSN").asBuildConfigString())
        // 使用統計的 Worker（backend/usage-stats）。
        buildConfigField(
            "String",
            "USAGE_STATS_URL",
            localProperty("USAGE_STATS_URL", "https://ginput-stats.jetpiggy.com/v1/daily").asBuildConfigString(),
        )
        // 雲端翻譯和改寫的 Worker（backend/ai）。
        buildConfigField(
            "String",
            "CLOUD_TEXT_URL",
            localProperty("CLOUD_TEXT_URL", "https://ginput-ai.jetpiggy.com/v1/text").asBuildConfigString(),
        )
        // GInput 的網站：下載頁、私隱政策和 latest.json。
        buildConfigField(
            "String",
            "SITE_URL",
            localProperty("SITE_URL", "https://ginput.jetpiggy.com/").asBuildConfigString(),
        )

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        if (hasReleaseSigning) {
            create("release") {
                storeFile = rootProject.file(releaseSigning.getProperty("storeFile"))
                storePassword = releaseSigning.getProperty("storePassword")
                keyAlias = releaseSigning.getProperty("keyAlias")
                keyPassword = releaseSigning.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            // 沒有 keystore.properties 的話，release 版不簽署，不能安裝。
            if (hasReleaseSigning) signingConfig = signingConfigs.getByName("release")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    buildFeatures {
        buildConfig = true
        compose = true
    }
    packaging {
        resources.excludes += "/META-INF/{AL2.0,LGPL2.1}"
    }
}

/**
 * 為 release 建置產生 assets/sentry-debug-meta.properties（io.sentry.ProguardUuids）。
 * Sentry SDK 送出當機或 ANR 報告時會附上這個 UUID，配合上傳的 mapping.txt 就能還原 R8 混淆後的堆疊；
 * 不引入 Sentry Gradle plugin，避免它自動插樁追蹤程式碼（ADR 0001、0015）。
 */
abstract class GenerateSentryDebugMetaTask : DefaultTask() {
    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    init {
        outputs.upToDateWhen { false }
    }

    @TaskAction
    fun generate() {
        val dir = outputDir.get().asFile
        dir.deleteRecursively()
        dir.mkdirs()
        val uuid = UUID.randomUUID().toString()
        dir.resolve("sentry-debug-meta.properties")
            .writeText("io.sentry.ProguardUuids=$uuid\n")
    }
}

androidComponents {
    onVariants(selector().withBuildType("release")) { variant ->
        val taskName = "generate${variant.name.replaceFirstChar(Char::uppercase)}SentryDebugMeta"
        val task = tasks.register<GenerateSentryDebugMetaTask>(taskName)
        variant.sources.assets?.addGeneratedSourceDirectory(task, GenerateSentryDebugMetaTask::outputDir)
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.10.01")

    implementation(composeBom)

    implementation(project(":engine"))
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-ktx:2.8.7")
    implementation("androidx.savedstate:savedstate-ktx:1.2.1")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    // 當機回報（MIT）；連帶 epitaph（MIT）。
    implementation("io.sentry:sentry-android-core:8.57.0")
    // 手寫（ADR 0013、0014）：Google ML Kit 數位墨水辨識，專有授權，不是開源；預設關閉。
    // 要用 19.0.0 或以上：18.1.0 的 libdigitalink.so 只支援 4 KB 記憶體分頁，Google Play 不接受（要支援 16 KB）。
    implementation("com.google.mlkit:digital-ink-recognition:19.0.0")
    testImplementation("junit:junit:4.13.2")
    // 只供單元測試解析 JSON（Android 內置 org.json，JVM 測試沒有）。
    testImplementation("org.json:json:20240303")
    debugImplementation("androidx.compose.ui:ui-tooling")
}
