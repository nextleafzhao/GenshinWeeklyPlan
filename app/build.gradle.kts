import groovy.json.JsonSlurper
import java.net.URLDecoder
import java.util.Properties

plugins {
    // AGP 9 内置 Kotlin，不再需要 org.jetbrains.kotlin.android 插件
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

/**
 * 把仓库内的 data-source 数据与头像同步进 APK 的 assets。
 * 数据只保留一份来源，安卓端不另存副本，避免两处漂移。
 */
abstract class SyncWebAssets : DefaultTask() {
    @get:InputDirectory
    abstract val webRoot: DirectoryProperty

    @get:OutputDirectory
    abstract val outDir: DirectoryProperty

    @TaskAction
    fun sync() {
        val web = webRoot.get().asFile
        val out = outDir.get().asFile
        out.deleteRecursively()
        out.mkdirs()

        web.resolve("data").copyRecursively(File(out, "data"), overwrite = true)
        web.resolve("locales").copyRecursively(File(out, "locales"), overwrite = true)

        val avatarOut = File(out, "avatars").apply { mkdirs() }
        @Suppress("UNCHECKED_CAST")
        val characters = JsonSlurper().parse(web.resolve("data/characters.json")) as List<Map<String, Any?>>
        for (record in characters) {
            val id = record["id"] as? String ?: continue
            val avatar = record["avatar"] as? String ?: continue
            val relative = URLDecoder.decode(avatar, "UTF-8").removePrefix("assets/")
            val source = web.resolve("assets").resolve(relative)
            if (source.isFile) source.copyTo(File(avatarOut, "$id.png"), overwrite = true)
        }
    }
}

val syncWebAssets = tasks.register<SyncWebAssets>("syncWebAssets") {
    webRoot.set(rootProject.layout.projectDirectory.dir("data-source"))
}

val keystorePropertiesFile = rootProject.file("keystore.properties")
val keystoreProperties = Properties().apply {
    if (keystorePropertiesFile.exists()) {
        keystorePropertiesFile.inputStream().use { load(it) }
    }
}

// 发布工作流按版本标签传入版本号；本地构建未传入时保持原有默认值。
val appVersionName = providers.gradleProperty("appVersionName").orNull ?: "1.0"
val appVersionCode = providers.gradleProperty("appVersionCode").orNull?.toInt() ?: 1

android {
    namespace = "dev.ysd.genshinplan"

    compileSdk {
        version = release(37) {
            minorApiLevel = 2
        }
    }

    defaultConfig {
        applicationId = "dev.ysd.genshinplan"
        minSdk = 26
        targetSdk = 36
        // versionCode 每次对外发布必须递增；versionName 是用户可见的版本号。
        versionCode = appVersionCode
        versionName = appVersionName
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        // 密钥信息放在仓库外的 keystore.properties；文件缺失时 release 退化为未签名包。
        if (keystorePropertiesFile.exists()) {
            create("release") {
                storeFile = file(keystoreProperties.getProperty("storeFile"))
                storePassword = keystoreProperties.getProperty("storePassword")
                keyAlias = keystoreProperties.getProperty("keyAlias")
                keyPassword = keystoreProperties.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            if (keystorePropertiesFile.exists()) {
                signingConfig = signingConfigs.getByName("release")
            }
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

    buildFeatures {
        compose = true
    }
}

androidComponents {
    onVariants { variant ->
        variant.sources.assets?.addGeneratedSourceDirectory(syncWebAssets, SyncWebAssets::outDir)
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.compose)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.material3)

    debugImplementation(libs.androidx.compose.ui.tooling)
    debugImplementation(libs.androidx.compose.ui.tooling.preview)

    testImplementation(libs.junit)
    testImplementation(libs.org.json)
}
