import java.security.KeyStore
import java.security.MessageDigest
import java.util.HexFormat
import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
    alias(libs.plugins.androidx.room)
}

val buildCommit = providers.gradleProperty("billioGitCommit").orElse(providers.provider {
    runCatching {
        providers.exec {
            workingDir(rootDir)
            commandLine("git", "rev-parse", "HEAD")
            isIgnoreExitValue = true
        }.standardOutput.asText.get().trim()
    }.getOrDefault("")
}).map { it.takeIf { hash -> hash.matches(Regex("[a-f0-9]{40}")) } ?: "unknown" }

val signingProperties = Properties().apply {
    val file = rootProject.file("keystore.properties")
    if (file.isFile) file.inputStream().use(::load)
}
val billioSigningFile = signingProperties.getProperty("storeFile")?.let(rootProject::file)
val billioSigningAlias = signingProperties.getProperty("keyAlias")
val billioStorePassword = signingProperties.getProperty("storePassword")
val billioKeyPassword = signingProperties.getProperty("keyPassword")
val billioCertificateSha256 = "E31F1C79B6F62FA5063F76C9ADF9552415E9EB8ABA6C72EE53CA024D8C22FA4E"
val officialVersion = 121
// Builds 95 and 96 are maintenance updates to 0.1.94; build 97 introduces 0.1.95. Update checks use the monotonic versionCode.
val buildVersion = providers.gradleProperty("billioReleaseTestVersionCode").orNull?.let {
    require(it == (officialVersion - 1).toString()) { "测试发行版本仅允许比正式版本低一级。" }
    it.toInt()
} ?: officialVersion
val billioVersionSuffix = "-fusion-r2-v$buildVersion"
val localUpdates = Properties().apply {
    rootProject.file("local.properties").takeIf { it.exists() }?.inputStream()?.use { load(it) }
}
fun updateSetting(key: String) = (providers.gradleProperty(key).orNull ?: localUpdates.getProperty(key, "")).trim()
val githubRepo = updateSetting("GITHUB_UPDATE_REPO")
val publicGateway = updateSetting("PUBLIC_UPDATE_GATEWAY_URL")
val betaProxy = updateSetting("BETA_UPDATE_PROXY_URL")
val r2DownloadBase = updateSetting("R2_DOWNLOAD_BASE_URL")
val backupDownloadUrl = updateSetting("BACKUP_DOWNLOAD_URL")
val publicConfigured = githubRepo.matches(Regex("[a-zA-Z0-9-]+/[a-zA-Z0-9_.-]+"))
fun quoted(value: String): String = "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"") + "\""
val verifyBillioSigning by tasks.registering {
    doLast {
        check(billioSigningFile?.isFile == true && !billioSigningAlias.isNullOrBlank() &&
            !billioStorePassword.isNullOrBlank() && !billioKeyPassword.isNullOrBlank()) {
            "请从受控备份恢复 Billio 正式 JKS 与本地 keystore.properties。"
        }
        val store = KeyStore.getInstance(billioSigningFile, billioStorePassword.toCharArray())
        check(store.getKey(billioSigningAlias, billioKeyPassword.toCharArray()) is java.security.PrivateKey) {
            "Billio 签名库缺少指定的正式私钥。"
        }
        val certificate = store.getCertificate(billioSigningAlias)
        val fingerprint = HexFormat.of().withUpperCase().formatHex(
            MessageDigest.getInstance("SHA-256").digest(certificate.encoded)
        )
        check(fingerprint == billioCertificateSha256) {
            "Billio 签名证书不匹配，已停止构建。实际 SHA-256：$fingerprint"
        }
        if (providers.gradleProperty("billioRequireUpdateSource").orNull == "true") {
            check(publicConfigured) { "发包前请配置 GITHUB_UPDATE_REPO。" }
        }
    }
}

tasks.configureEach {
    if (name in setOf("validateSigningRelease", "signReleaseBundle")) {
        dependsOn(verifyBillioSigning)
    }
}

val withLiteRt = providers.gradleProperty("billioLiteRt").map { it.toBooleanStrict() }.orElse(true).get()

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

android {
    namespace = "com.foldledger.app"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.foldledger.app"
        minSdk = 26
        if (withLiteRt) ndk { abiFilters += "arm64-v8a" }
        targetSdk = 35
        versionCode = buildVersion
        versionName = when (buildVersion) {
            in 94..96 -> "0.1.94"
            97 -> "0.1.95"
            98 -> "0.1.96"
            99 -> "0.1.97"
            100, 101, 102, 103, 104, 105, 106, 107 -> "0.1.98"
            108, 109, 110, 111, 112 -> "0.1.99"
            113, 114 -> "0.1.100"
            115, 116, 117, 118 -> "0.1.101"
            119 -> "0.1.102"
            120 -> "0.1.103"
            121 -> "0.1.104"
            else -> "0.1.$buildVersion"
        }
        buildConfigField("String", "GIT_COMMIT", "\"${buildCommit.get()}\"")
        buildConfigField("String", "GITHUB_UPDATE_REPO", quoted(githubRepo))
        buildConfigField("String", "PUBLIC_UPDATE_GATEWAY_URL", quoted(publicGateway))
        buildConfigField("String", "BETA_UPDATE_PROXY_URL", quoted(betaProxy))
        buildConfigField("String", "R2_DOWNLOAD_BASE_URL", quoted(r2DownloadBase))
        buildConfigField("String", "BACKUP_DOWNLOAD_URL", quoted(backupDownloadUrl))

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    val billioSigning = signingConfigs.create("release") {
        storeFile = billioSigningFile
        storePassword = billioStorePassword
        keyAlias = billioSigningAlias
        keyPassword = billioKeyPassword
    }

    // A missing local preview key must never fall back to the daily or Android debug key.
    val uxSigning = signingConfigs.create("uxPreview") {
        val passwordFile = rootProject.file(".local-signing/ux-preview.pass")
        val password = passwordFile.takeIf { it.isFile }?.readText()?.trim()
        storeFile = rootProject.file(".local-signing/ux-preview.p12")
        storePassword = password
        keyAlias = "ux-preview"
        keyPassword = password
        storeType = "PKCS12"
    }

    buildTypes {
        debug {
            versionNameSuffix = billioVersionSuffix
        }
        create("paymentLab") {
            initWith(getByName("debug"))
            applicationIdSuffix = ".lab.payments"
            versionNameSuffix = "-simulator"
            matchingFallbacks += "debug"
        }
        create("r2Probe") {
            initWith(getByName("debug"))
            applicationIdSuffix = ".lab"
            versionNameSuffix = "-r2-isolated"
            matchingFallbacks += "debug"
        }
        create("uxPreview") {
            initWith(getByName("debug"))
            versionNameSuffix = "-ux-1912.10"
            signingConfig = uxSigning
            isDebuggable = providers.gradleProperty("uxLocalFixtures").orNull == "true"
            matchingFallbacks += "debug"
        }
        create("uiLab") {
            initWith(getByName("debug"))
            applicationIdSuffix = ".uilab"
            versionNameSuffix = "-native-refined-uilab"
            matchingFallbacks += "debug"
        }
        release {
            signingConfig = billioSigning
            isDebuggable = false
            manifestPlaceholders["billioUpdateConfigured"] = publicConfigured.toString()
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    buildTypes.create("performance") {
        initWith(buildTypes.getByName("release"))
        signingConfig = signingConfigs.getByName("debug")
        versionNameSuffix = "-m5-performance"
        matchingFallbacks += "release"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    testOptions {
        unitTests {
            isIncludeAndroidResources = true
            isReturnDefaultValues = true
        }
    }

    sourceSets {
        if (withLiteRt) getByName("main").apply {
            java.srcDir("src/litert/java")
            resources.srcDir("src/litert/resources")
        }
        getByName("test").assets.srcDir("$projectDir/schemas")
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

androidComponents {
    onVariants(selector().withBuildType("uxPreview")) { preview ->
        preview.applicationId.set("cn.billio.fold.next.ux1912.v86")
        preview.outputs.forEach { it.versionCode.set(90) }
    }
}

room {
    schemaDirectory("$projectDir/schemas")
}

dependencies {
    lintChecks(project(":design-lint"))
    if (withLiteRt) implementation(libs.litertlm)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.process)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.viewmodel.savedstate)
    implementation(libs.androidx.navigation.compose)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material3.adaptive.navigation.suite)
    implementation(libs.androidx.compose.material3.adaptive)
    implementation(libs.androidx.compose.material3.adaptive.layout)

    implementation(libs.androidx.window)
    implementation(libs.androidx.window.core)

    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)

    implementation(libs.androidx.datastore.preferences)
    implementation("androidx.security:security-crypto:1.1.0")
    implementation(libs.okhttp)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)
    // 已适配页面无障碍读不到文字时的本机 OCR 补救；模型随 APK 捆绑，不调用云端。
    implementation("com.google.mlkit:text-recognition-chinese:16.0.1")
    // WinZip AES support for local IAS archives.
    implementation(files("libs/zip4j-2.12.0.jar"))

    debugImplementation(libs.androidx.compose.ui.tooling)
    debugImplementation(libs.androidx.compose.ui.test.manifest)

    add("uiLabImplementation", libs.androidx.compose.ui.test.manifest)
    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core.ktx)
    testImplementation(libs.androidx.test.ext.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.androidx.room.testing)
    testImplementation(libs.androidx.window.testing)
    testImplementation(platform(libs.androidx.compose.bom))
    testImplementation(libs.androidx.compose.ui.test.junit4)
}

val checkDesignSource by tasks.registering(Exec::class) {
    group = "verification"
    description = "Reject new UI design violations against the reviewed statement baseline."
    workingDir(rootProject.projectDir)
    val interpreter = providers.gradleProperty("designPython").orElse(
        if (System.getProperty("os.name").startsWith("Windows")) "python" else "python3"
    )
    commandLine(interpreter.get(), "-B", "tools/design/check_design.py")
}

tasks.named("preBuild") { dependsOn(checkDesignSource) }
val designCompliance by tasks.registering {
    group = "verification"
    description = "Check source ownership and resolved design calls in both Android variants."
    dependsOn(checkDesignSource, "lintDebug", "lintUiLab")
}
tasks.matching { it.name == "assembleDebug" }.configureEach { dependsOn("lintDebug") }
tasks.matching { it.name == "assembleUiLab" }.configureEach { dependsOn("lintUiLab") }
tasks.named("check") { dependsOn(designCompliance) }
