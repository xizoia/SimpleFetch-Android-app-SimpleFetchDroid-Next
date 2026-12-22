pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    // 允许 init.gradle 注入的镜像仓库参与解析（默认 PREFER_PROJECT）
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "SimpleFetchDroid"
include(":app")
