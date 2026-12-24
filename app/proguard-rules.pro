# 保留 WebView JavaScript 桥接方法（主线账号 / 绑定网页使用）
-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}

# Compose / Kotlin 协程 / protobuf 由 AAR 消费者规则处理，这里仅保留必要注解
-keepattributes *Annotation*, InnerClasses, Signature, Exceptions

# 反射调用的是 Android 框架 BluetoothGatt 方法，无需保留本应用类
-dontwarn kotlinx.coroutines.**
-dontwarn kotlinx.collections.**
