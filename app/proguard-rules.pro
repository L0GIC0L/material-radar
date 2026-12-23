# kotlinx.serialization keeps its generated serializers via its own consumer rules.
# MapLibre brings its rules along; these optional helpers of OkHttp are not on Android.
-dontwarn org.bouncycastle.jsse.**
-dontwarn org.conscrypt.**
-dontwarn org.openjsse.**
