# Keep line numbers so crash stack traces stay readable.
-keepattributes SourceFile,LineNumberTable
# Retrofit reads generic return types (ApiResponse<T>) from method signatures.
-keepattributes Signature,InnerClasses,EnclosingMethod,RuntimeVisibleAnnotations,RuntimeVisibleParameterAnnotations,AnnotationDefault
-renamesourcefileattribute SourceFile

# Moshi models use generated adapters (@JsonClass(generateAdapter = true));
# keep model class names so the generated *JsonAdapter lookups resolve.
-keep class com.fuwanime.data.remote.** { *; }
# Backup file models (also @JsonClass): the backup format must survive minification.
-keep class com.fuwanime.data.backup.** { *; }
-keep class com.fuwanime.data.local.*Entity* { *; }
# Room stores these enum names as strings; renaming constants would break restored data.
-keepclassmembers enum com.fuwanime.data.local.** { *; }

# Retrofit service interfaces are accessed via reflection.
-keep,allowobfuscation interface com.fuwanime.data.remote.AnimeApiService
-keep,allowobfuscation,allowshrinking class kotlin.coroutines.Continuation
-keep,allowobfuscation,allowshrinking interface retrofit2.Call
-keep,allowobfuscation,allowshrinking class retrofit2.Response

# MangaDex DTOs (@JsonClass): keep so generated Moshi adapters resolve after R8.
-keep class com.fuwanime.data.manga.** { *; }
# Account, comments and community DTOs (@JsonClass): keep models + generated adapters after R8.
-keep class com.fuwanime.data.account.** { *; }
-keep class com.fuwanime.data.comments.** { *; }
-keep class com.fuwanime.data.community.** { *; }
# Leaderboard, donate, meta and sync DTOs (@JsonClass): same Moshi reflection rule as above.
-keep class com.fuwanime.data.leaderboard.** { *; }
-keep class com.fuwanime.data.donate.** { *; }
-keep class com.fuwanime.data.meta.** { *; }
-keep class com.fuwanime.data.sync.** { *; }

# Rust core: JNA loads the library and reflects on the generated UniFFI bindings; RustCore is found by name (NativeCore).
-keep class com.sun.jna.** { *; }
-keep class * implements com.sun.jna.** { *; }
-keep class uniffi.** { *; }
-keep class com.fuwanime.data.core.RustCore { *; }
-dontwarn java.awt.**
