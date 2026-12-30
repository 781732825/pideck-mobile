# PiDeck 原生客户端 R8 规则（0.5.80 起 release 开 minify + shrinkResources）。
#
# 本项目没有反射驱动的业务代码，主要风险只有三处：
# 1. kotlinx.serialization：@Serializable 类的 serializer 由编译器生成，R8 自带规则已覆盖，
#    这里再保留 PideckJson 用到的 Json 配置相关不必要；
# 2. OkHttp / Okio / 各 okhttp 依赖自带 consumer rules；
# 3. 若以后引入反射或 Hilt 的自定义绑定之外的东西，再往这里加。
#
# 保留行号信息，崩溃栈仍可读；去掉日志。
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# 关掉构建期日志（release 里android.util.Log.v/d 之类留着没用）。
-assumenosideeffects class android.util.Log {
    public static int v(...);
    public static int d(...);
}

# Hilt / Dagger 生成代码与 Android 组件由自带规则处理，这里只显式保留
# 使用系统框架注册的入口（Manifest 声明的组件 R8 默认 keep，写出来防误删）。
-keep class dev.pideck.nativeapp.PiDeckApp { <init>(); }
-keep class dev.pideck.nativeapp.MainActivity { <init>(); }
-keep class dev.pideck.nativeapp.watch.LiveSyncService { <init>(); }
-keep class dev.pideck.nativeapp.watch.RunWatchService { <init>(); }

# androidx.security.crypto 依赖的 Tink 引用了 errorprone 的编译期注解（运行时不存在），
# 这些类只在编译期存在，R8 找不到定义时可安全忽略（AGP 生成的 missing_rules.txt 同款）。
-dontwarn com.google.errorprone.annotations.CanIgnoreReturnValue
-dontwarn com.google.errorprone.annotations.CheckReturnValue
-dontwarn com.google.errorprone.annotations.Immutable
-dontwarn com.google.errorprone.annotations.RestrictedApi
