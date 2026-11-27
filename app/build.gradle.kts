import java.security.MessageDigest

plugins { id("com.android.application"); id("org.jetbrains.kotlin.android"); id("maven-publish") }

// Signing material is supplied by the release job, never stored in the project.
val signingEnvironment = listOf(
    "ANDROID_KEYSTORE_PATH", "ANDROID_KEYSTORE_PASSWORD", "ANDROID_KEY_ALIAS", "ANDROID_KEY_PASSWORD"
).associateWith { System.getenv(it)?.takeIf(String::isNotBlank) }
val hasReleaseSigning = signingEnvironment.values.all { it != null }
check(signingEnvironment.values.none { it != null } || hasReleaseSigning) {
    "Incomplete Android signing environment; all four ANDROID_KEY* variables are required"
}
val releaseCode = System.getenv("RELEASE_VERSION_CODE")?.also {
    check(it.matches(Regex("[1-9][0-9]{0,9}")) && (it.toLongOrNull() ?: Long.MAX_VALUE) <= 2100000000L) {
        "RELEASE_VERSION_CODE must be an integer from 1 through 2100000000"
    }
}?.toInt()
val releaseName = System.getenv("RELEASE_VERSION_NAME")?.also {
    check(it.matches(Regex("[0-9]+\\.[0-9]+\\.[0-9]+(?:-[A-Za-z0-9][A-Za-z0-9.-]*)?")) && it.length <= 64) {
        "RELEASE_VERSION_NAME must be X.Y.Z with an optional safe prerelease suffix (max 64 characters)"
    }
}
android {
    namespace = "com.dkict.hermesvox"
    compileSdk = 35
    defaultConfig { applicationId = "com.dkict.hermesvox"; minSdk = 31; targetSdk = 35; versionCode = releaseCode ?: 1; versionName = releaseName ?: "0.1.0" }
    if (hasReleaseSigning) {
        signingConfigs.create("production") {
            storeFile = file(signingEnvironment.getValue("ANDROID_KEYSTORE_PATH")!!)
            storePassword = signingEnvironment.getValue("ANDROID_KEYSTORE_PASSWORD")
            keyAlias = signingEnvironment.getValue("ANDROID_KEY_ALIAS")
            keyPassword = signingEnvironment.getValue("ANDROID_KEY_PASSWORD")
        }
        buildTypes.getByName("release") { signingConfig = signingConfigs.getByName("production") }
    }
    androidResources { noCompress += "zip" }
    buildFeatures { buildConfig = true }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
    testOptions { unitTests.isReturnDefaultValues = true }
}
// Inspect the resolved graph too: aggregate tasks such as `build` must not
// silently produce unsigned releases. Debug-only tasks do not hit this gate.
gradle.taskGraph.whenReady {
    if (allTasks.any { it.project == project && it.name.contains("Release", ignoreCase = true) }) {
        check(hasReleaseSigning) { "Release tasks require all four ANDROID_KEY* signing environment variables" }
        check(releaseCode != null && releaseName != null) {
            "Release tasks require explicit RELEASE_VERSION_CODE and RELEASE_VERSION_NAME"
        }
        check(file(signingEnvironment.getValue("ANDROID_KEYSTORE_PATH")!!).isFile) { "Release keystore file is missing" }
    }
}

dependencies {
    implementation(files("libs/sherpa-onnx-2.0.3.aar"))
    implementation("com.alphacephei:vosk-android:0.3.47@aar")
    implementation("net.java.dev.jna:jna:5.13.0@aar")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
    testImplementation("com.squareup.okhttp3:mockwebserver:4.12.0")
}

// Refuse a deceptively small APK without the offline model. Network access is
// deliberately an explicit developer preparation step, not an app/build fallback.
val verifyBundledModel by tasks.registering {
    val models = listOf(
        layout.projectDirectory.file("src/main/assets/vosk-model-small-nl-0.22.zip") to "039811c3b829de64e4f123a9f684a53784005b212a346ac0b899dc7efce2ed0a",
        layout.projectDirectory.file("src/main/assets/vosk-model-spk-0.4.zip") to "a74d8f51144484813e16af689bb0f916b7a111e2347f467c4933c1166097b5a7"
    )
    inputs.files(models.map { it.first })
    doLast {
        for ((model, expected) in models) {
            check(model.asFile.isFile) { "Run python3 scripts/prepare-model.py first (missing ${model.asFile.name})" }
            val digest = MessageDigest.getInstance("SHA-256")
            model.asFile.inputStream().use { input ->
                val buffer = ByteArray(65536)
                while (true) { val n = input.read(buffer); if (n < 0) break; digest.update(buffer, 0, n) }
            }
            check(digest.digest().joinToString("") { "%02x".format(it) } == expected) { "Bundled model checksum mismatch: ${model.asFile.name}" }
        }
    }
}
tasks.named("preBuild") { dependsOn(verifyBundledModel) }

val verifyPapRuntime by tasks.registering {
    val runtime = layout.projectDirectory.file("libs/sherpa-onnx-2.0.3.aar")
    inputs.file(runtime)
    doLast {
        check(runtime.asFile.isFile) { "Run python3 scripts/prepare-pap-runtime.py first" }
        val digest = MessageDigest.getInstance("SHA-256")
        runtime.asFile.inputStream().use { input ->
            val buffer = ByteArray(65536)
            while (true) { val n = input.read(buffer); if (n < 0) break; digest.update(buffer, 0, n) }
        }
        check(digest.digest().joinToString("") { "%02x".format(it) } == "4c766e2e74c9d33d595338c21fe3b305c73ba45d47e96a235675c33142a2ec50") { "Sherpa runtime checksum mismatch" }
    }
}
tasks.named("preBuild") { dependsOn(verifyPapRuntime) }

val ciPackageVersion = System.getenv("CI_PACKAGE_VERSION") ?: "0.1.0-dev"
afterEvaluate {
    publishing {
        publications {
            register<MavenPublication>("debugApk") {
                groupId = "com.dkict.hermesvox"
                artifactId = "hermes-vox-debug"
                version = ciPackageVersion
                artifact(layout.buildDirectory.file("outputs/apk/debug/app-debug.apk")) {
                    builtBy(tasks.named("assembleDebug"))
                }
            }
        }
        repositories {
            maven {
                name = "GitHubPackages"
                url = uri("https://maven.pkg.github.com/unf0rg0tt3n/hermes-vox")
                credentials {
                    username = System.getenv("GITHUB_ACTOR") ?: "unf0rg0tt3n"
                    password = System.getenv("GITHUB_TOKEN")
                }
            }
        }
    }
}

