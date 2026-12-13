# Nextcloud Deck ProGuard / R8 Rules

# Dontwarn for optional transitive library dependencies
-dontwarn pl.droidsonroids.gif.GifDrawable

# ------------------------------------------------------------------------------
# Nextcloud Single-Sign-On (SSO) & AIDL Inter-Process Communication (IPC)
# ------------------------------------------------------------------------------
# Nextcloud SSO communicates with the Nextcloud Android App (proxy) via AIDL IPC.
# All AIDL interfaces, stubs, proxies, parcelables, models, and exceptions must be
# kept completely intact to guarantee cross-process IPC and serialization work.
-keep class com.nextcloud.android.sso.** { *; }
-keep interface com.nextcloud.android.sso.** { *; }

# Nextcloud & Niedermann support libraries
-keep class com.nextcloud.android.common.** { *; }
-keep class it.niedermann.nextcloud.sso.** { *; }
-keep class it.niedermann.nextcloud.exception.** { *; }
-keep class it.niedermann.nextcloud.ocs.** { *; }
-keep class it.niedermann.nextcloud.commons.** { *; }
-keep class it.niedermann.android.commons.** { *; }
-keep class it.niedermann.android.crosstabdnd.** { *; }
-keep class it.niedermann.android.tablayouthelper.** { *; }

# ------------------------------------------------------------------------------
# Data Models & Serialization (Gson, Retrofit, Room)
# ------------------------------------------------------------------------------
# Keep all application models serialized over Gson / Retrofit / Room
-keep class it.niedermann.nextcloud.deck.model.** { *; }

# Gson rules
-keepattributes Signature, *Annotation*, EnclosingMethod, InnerClasses
-keepclassmembers class * {
    @com.google.gson.annotations.SerializedName <fields>;
}
-keep class com.google.gson.** { *; }

# Retrofit & OkHttp
-keepattributes RuntimeVisibleAnnotations, RuntimeVisibleParameterAnnotations
-keep interface it.niedermann.nextcloud.deck.remote.api.** { *; }
-keepclassmembers interface it.niedermann.nextcloud.deck.remote.api.** { *; }
-keepclassmembers,allowobfuscation interface * {
    @retrofit2.http.* <methods>;
}
-dontwarn retrofit2.**
-dontwarn okhttp3.**
-keep class retrofit2.** { *; }

# ------------------------------------------------------------------------------
# Room Database
# ------------------------------------------------------------------------------
-keep class it.niedermann.nextcloud.deck.database.** { *; }
-keep @androidx.room.Entity class * { *; }
-keep @androidx.room.Dao interface * { *; }
-keepclassmembers class * {
    @androidx.room.TypeConverter *;
}

# ------------------------------------------------------------------------------
# Glide Image Loading
# ------------------------------------------------------------------------------
-keep public class * extends com.bumptech.glide.module.AppGlideModule
-keep class * implements com.bumptech.glide.module.GlideModule
-keepclassmembers class * implements com.bumptech.glide.module.GlideModule {
    public <init>(...);
}
-keep class com.bumptech.glide.integration.** { *; }
-keepclassmembers class * {
    @com.bumptech.glide.annotation.GlideOption <methods>;
    @com.bumptech.glide.annotation.GlideModule <methods>;
}

# ------------------------------------------------------------------------------
# Standard Android & Java Keep Rules
# ------------------------------------------------------------------------------
# Parcelables
-keep class * implements android.os.Parcelable {
    public static final android.os.Parcelable$Creator *;
}

# Serializables
-keepnames class * implements java.io.Serializable
-keepclassmembers class * implements java.io.Serializable {
    static final long serialVersionUID;
    private static final java.io.ObjectStreamField[] serialPersistentFields;
    !static !transient <fields>;
    private void writeObject(java.io.ObjectOutputStream);
    private void readObject(java.io.ObjectInputStream);
    java.lang.Object writeReplace();
    java.lang.Object readResolve();
}

# Enums
-keepclassmembers enum * {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}

# Custom Views & Preferences referenced in XML
-keepclassmembers class * extends android.view.View {
    public <init>(android.content.Context);
    public <init>(android.content.Context, android.util.AttributeSet);
    public <init>(android.content.Context, android.util.AttributeSet, int);
    public void set*(...);
}
-keepclassmembers class * extends androidx.preference.Preference {
    public <init>(android.content.Context, android.util.AttributeSet);
    public <init>(android.content.Context, android.util.AttributeSet, int);
}

# Stack traces in production builds
-renamesourcefileattribute SourceFile
-keepattributes SourceFile,LineNumberTable
