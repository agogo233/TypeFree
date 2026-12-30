# Preserve generic signatures, annotations, and stack trace line info for Gson TypeToken & crash reports
-keepattributes Signature, *Annotation*, EnclosingMethod, InnerClasses, SourceFile, LineNumberTable
-keep class com.google.gson.reflect.TypeToken { *; }
-keep class * extends com.google.gson.reflect.TypeToken

# Safety net for any DTO using Gson @SerializedName
-keepclassmembers,allowobfuscation class * {
    @com.google.gson.annotations.SerializedName <fields>;
}

# Keep data & offline models (including default no-arg <init>() and all fields) for Gson / reflection serialization
-keep class com.typefree.ime.data.** {
    <init>(...);
    <fields>;
    *;
}
-keep class com.typefree.core.offline.** {
    <init>(...);
    <fields>;
    *;
}
-keep class com.typefree.core.ime.trigger.** {
    <init>(...);
    <fields>;
    *;
}
-keep class com.typefree.ime.localai.SlmDownloadSource {
    <init>(...);
    <fields>;
    *;
}
-keep class com.typefree.ime.localai.PersistedRegistryFile {
    <init>(...);
    <fields>;
    *;
}
-keep class com.typefree.ime.network.GitHubReleaseDto {
    <init>(...);
    <fields>;
    *;
}
-keep class com.typefree.ime.network.GitHubAssetDto {
    <init>(...);
    <fields>;
    *;
}

# Keep Sherpa-ONNX JNI classes (bundled AAR proguard.txt is empty)
-keep class com.k2fsa.sherpa.onnx.** { *; }

# Keep cross-process AIDL interfaces and Parcelables for :local_ai service
-keep class com.typefree.ime.localai.AsrParams { *; }
-keep class com.typefree.ime.localai.GenRequest { *; }
-keep class com.typefree.ime.localai.RuntimeMetrics { *; }
-keep interface com.typefree.ime.localai.ILocalAiService { *; }
-keep interface com.typefree.ime.localai.IAsrCallback { *; }
-keep interface com.typefree.ime.localai.ITokenCallback { *; }
-keep class com.typefree.ime.localai.ILocalAiService$** { *; }
-keep class com.typefree.ime.localai.IAsrCallback$** { *; }
-keep class com.typefree.ime.localai.ITokenCallback$** { *; }
