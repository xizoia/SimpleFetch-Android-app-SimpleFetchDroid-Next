// SimpleFetchDroid — SF Next 分支（Compose + Mochi UI 路线）
// main 分支保持手写 build.sh / 无 AndroidX 的原路线；本分支走 Gradle + Kotlin + Compose。
plugins {
    id("com.android.application") version "8.13.2" apply false
    id("org.jetbrains.kotlin.android") version "2.3.21" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.3.21" apply false
}
