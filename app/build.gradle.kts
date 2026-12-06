import groovy.json.JsonOutput
import groovy.json.JsonSlurper
import java.io.File
import java.security.MessageDigest
import java.util.zip.ZipFile

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

val updateRepository = providers.gradleProperty("updateRepository").orElse("xieqiong111/aura-music").get()
val updateMirrorBase = providers.gradleProperty("updateMirrorBase").orElse("").get().trimEnd('/')
require(updateRepository.matches(Regex("[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+"))) { "updateRepository must be owner/repo" }
fun quoted(value: String) = "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"") + "\""
fun signingEnv(primary: String, fallback: String): String? =
    providers.environmentVariable(primary).orNull?.takeIf { it.isNotBlank() }
        ?: providers.environmentVariable(fallback).orNull?.takeIf { it.isNotBlank() }
val signingPath = signingEnv("AURA_KEYSTORE_PATH", "PRISM_KEYSTORE_PATH")
val signingPassword = signingEnv("AURA_KEYSTORE_PASSWORD", "PRISM_KEYSTORE_PASSWORD")
val signingAlias = signingEnv("AURA_KEY_ALIAS", "PRISM_KEY_ALIAS")
val signingKeyPassword = signingEnv("AURA_KEY_PASSWORD", "PRISM_KEY_PASSWORD")
val distributionSigning = listOf(signingPath, signingPassword, signingAlias, signingKeyPassword).all { !it.isNullOrBlank() }
val updateFeedEnabled = providers.gradleProperty("auraDisableUpdates").orElse("false").get() != "true" &&
    updateRepository != "shellvon/prismaura-tv"

android {
    namespace = "tv.prism"
    compileSdk = 37
    defaultConfig {
        applicationId = "music.aura.tv"
        minSdk = 23
        targetSdk = 34
        versionCode = providers.gradleProperty("appVersionCode").orElse("1").get().toInt()
        versionName = providers.gradleProperty("appVersionName").orElse("0.1.0").get()
        buildConfigField("boolean", "AURA_UPDATE_FEED_CONFIGURED", updateFeedEnabled.toString())
        buildConfigField("String", "UPDATE_REPOSITORY", quoted(updateRepository))
        buildConfigField("String", "UPDATE_MIRROR_BASE", quoted(updateMirrorBase))
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
    buildFeatures { compose = true; buildConfig = true }
    if (distributionSigning) signingConfigs.create("distribution") {
        storeFile = file(signingPath!!)
        storePassword = signingPassword
        keyAlias = signingAlias
        keyPassword = signingKeyPassword
    }
    buildTypes {
        debug {
            if (distributionSigning) signingConfig = signingConfigs.getByName("distribution")
        }
        release {
            if (distributionSigning) signingConfig = signingConfigs.getByName("distribution")
            isMinifyEnabled = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            isShrinkResources = true
        }
        create("minified") {
            initWith(getByName("release"))
            signingConfig = signingConfigs.getByName("debug")
            matchingFallbacks += listOf("release")
        }
    }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
}

fun verifyMinifiedOutput(variant: String, apkFile: File, mappingDir: File) {
    check(apkFile.isFile) { "[$variant] Missing APK: ${apkFile.path}" }
    val mappingFile = mappingDir.resolve("mapping.txt")
    check(mappingFile.isFile && mappingFile.length() > 0L) {
        "[$variant] Missing or empty R8 mapping file: ${mappingFile.path}"
    }
    val seedsFile = mappingDir.resolve("seeds.txt")
    check(seedsFile.isFile) { "[$variant] Missing R8 seeds file: ${seedsFile.path}" }
    val seeds = seedsFile.readLines().toSet()
    val requiredSeeds = listOf(
        "tv.prism.MainActivity",
        "tv.prism.playback.PlaybackService",
        "tv.prism.sources.PluginService",
        "tv.prism.sources.PluginService\$Bridge: void request(java.lang.String,java.lang.String)",
        "tv.prism.sources.PluginService\$Bridge: void abortRequest(java.lang.String)",
        "tv.prism.sources.PluginService\$Bridge: void result(java.lang.String,java.lang.String)",
        "tv.prism.sources.PluginService\$Bridge: java.lang.String cookies(java.lang.String,java.lang.String)",
        "org.yaml.snakeyaml.Yaml",
        "org.yaml.snakeyaml.constructor.SafeConstructor",
        "androidx.work.impl.WorkDatabase_Impl",
    )
    val missingSeeds = requiredSeeds.filterNot { it in seeds }
    check(missingSeeds.isEmpty()) {
        "[$variant] Required runtime entry points were stripped or not seeded by R8:\n${missingSeeds.joinToString("\n")}"
    }
    val missingRulesFile = mappingDir.resolve("missing_rules.txt")
    if (missingRulesFile.isFile) {
        val criticalMissing = missingRulesFile.readLines().filter { line ->
            val trimmed = line.trim()
            trimmed.isNotEmpty() && !trimmed.startsWith("#") &&
                (trimmed.contains("tv.prism.") || trimmed.contains("org.yaml.snakeyaml."))
        }
        check(criticalMissing.isEmpty()) {
            "[$variant] R8 reported missing rules for app/YAML classes:\n${criticalMissing.joinToString("\n")}"
        }
    }
    ZipFile(apkFile).use { zip ->
        check(zip.getEntry("assets/phone_remote.html") != null) {
            "[$variant] APK missing assets/phone_remote.html"
        }
        check(zip.getEntry("classes.dex") != null) {
            "[$variant] APK missing classes.dex"
        }
    }
}

tasks.register("verifyReleaseGuardrails") {
    group = "verification"
    description = "Build minified APK and verify R8 seeds, mapping, and assets parity with release"
    dependsOn("assembleMinified")
    val apkProvider = layout.buildDirectory.file("outputs/apk/minified/app-minified.apk")
    val mappingProvider = layout.buildDirectory.dir("outputs/mapping/minified")
    doLast {
        verifyMinifiedOutput("minified", apkProvider.get().asFile, mappingProvider.get().asFile)
    }
}

val requireReleaseKey = tasks.register("requireReleaseKey") {
    doLast { check(distributionSigning) { "Release requires AURA_KEYSTORE_PATH/PASSWORD/AURA_KEY_ALIAS/PASSWORD (or legacy PRISM_KEYSTORE_*); reuse the existing keystore to support updates. See docs/aura/RELEASE-AND-SYNC.md" } }
}
tasks.matching { it.name == "preReleaseBuild" }.configureEach { dependsOn(requireReleaseKey) }

tasks.register("prepareReleaseAssets") {
    group = "publishing"
    description = "Build and validate the APK, release notes and mirror manifest"
    dependsOn("assembleRelease", "lintRelease")
    doLast {
        val output = layout.buildDirectory.dir("release-assets").get().asFile.apply { mkdirs() }
        val apk = layout.buildDirectory.file("outputs/apk/release/app-release.apk").get().asFile
        val mappingDir = layout.buildDirectory.dir("outputs/mapping/release").get().asFile
        verifyMinifiedOutput("release", apk, mappingDir)
        val metadataFile = layout.buildDirectory.file("outputs/apk/release/output-metadata.json").get().asFile
        val metadata = JsonSlurper().parse(metadataFile) as Map<*, *>
        val element = (metadata["elements"] as List<*>).single() as Map<*, *>
        val version = element["versionName"] as String
        val tag = providers.environmentVariable("RELEASE_TAG").orElse("v$version").get()
        check(tag.matches(Regex("v\\d+\\.\\d+\\.\\d+")) && tag == "v$version") { "Release tag must match versionName" }
        val changelog = rootProject.file("CHANGELOG.md").readText()
        val notes = Regex("^## Unreleased[^\\n]*\\n(.*?)(?=^## |\\z)", setOf(RegexOption.MULTILINE, RegexOption.DOT_MATCHES_ALL))
            .find(changelog)?.groupValues?.get(1)?.trim().orEmpty()
        check(notes.isNotBlank()) { "Write release notes under CHANGELOG.md / Unreleased first" }
        check(updateMirrorBase.isEmpty() || updateMirrorBase.startsWith("https://")) { "Release mirror must use HTTPS" }
        val apkName = "Aura-Music.apk"
        apk.copyTo(output.resolve(apkName), overwrite = true)
        val digest = MessageDigest.getInstance("SHA-256")
        apk.inputStream().use { input ->
            val buffer = ByteArray(32 * 1024)
            while (true) { val count = input.read(buffer); if (count < 0) break; digest.update(buffer, 0, count) }
        }
        val sha256 = digest.digest().joinToString("") { "%02x".format(it.toInt() and 255) }
        val download = if (updateMirrorBase.isNotEmpty()) "$updateMirrorBase/$tag/$apkName"
            else "https://github.com/$updateRepository/releases/download/$tag/$apkName"
        val manifest = linkedMapOf(
            "tag_name" to tag, "draft" to false, "prerelease" to false,
            "html_url" to "https://github.com/$updateRepository/releases/tag/$tag", "body" to notes,
            "assets" to listOf(mapOf("name" to apkName, "state" to "uploaded", "size" to apk.length(),
                "digest" to "sha256:$sha256", "browser_download_url" to download)),
        )
        output.resolve("latest.json").writeText(JsonOutput.prettyPrint(JsonOutput.toJson(manifest)) + "\n")
        output.resolve("notes.md").writeText(notes + "\n")
        output.resolve("SHA256SUMS.txt").writeText("$sha256  $apkName\n")
    }
}

dependencies {
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20250517")
    testImplementation("com.squareup.okhttp3:mockwebserver:4.12.0")
    implementation("org.yaml:snakeyaml:2.5")
    implementation(platform("androidx.compose:compose-bom:2026.09.00"))
    implementation("androidx.activity:activity-compose:1.9.2")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.tv:tv-material:1.0.0")
    implementation("androidx.media3:media3-exoplayer:1.11.1")
    implementation("androidx.media3:media3-exoplayer-dash:1.11.1")
    implementation("androidx.media3:media3-exoplayer-hls:1.11.1")
    implementation("androidx.media3:media3-session:1.11.1")
    implementation("io.coil-kt:coil-compose:2.7.0")
    implementation("androidx.palette:palette:1.0.0")
    implementation("androidx.profileinstaller:profileinstaller:1.4.1")
    implementation("com.google.zxing:core:3.5.3")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.6")
    implementation("androidx.work:work-runtime-ktx:2.9.1")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    androidTestImplementation("androidx.test:runner:1.6.2")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    androidTestImplementation("com.squareup.okhttp3:mockwebserver:4.12.0")
}
