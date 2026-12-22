// 本地默认优先使用国内镜像；CI 传入 -PuseMirrors=false，直接使用官方仓库，避免镜像故障导致构建失败。
pluginManagement {
    val useMirrors = providers.gradleProperty("useMirrors").orNull != "false"

    repositories {
        if (useMirrors) {
            maven("https://maven.aliyun.com/repository/gradle-plugin")
            maven("https://maven.aliyun.com/repository/google")
            maven("https://maven.aliyun.com/repository/public")
        }
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    val useMirrors = providers.gradleProperty("useMirrors").orNull != "false"

    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        if (useMirrors) {
            maven("https://maven.aliyun.com/repository/google")
            maven("https://maven.aliyun.com/repository/public")
        }
        google()
        mavenCentral()
    }
}

rootProject.name = "GenshinWeeklyPlan"
include(":app")
