# The source is public, so names stay readable in crash reports.
-dontobfuscate

# JavaSteam creates messages through reflection, and protobuf looks its accessors up by name.
# Only the members are kept: message types that the app never uses can still be removed.
-keepclassmembers class * extends com.google.protobuf.GeneratedMessage { *; }
-keepclassmembers class * extends com.google.protobuf.GeneratedMessage$Builder { *; }
-keepclassmembers enum * implements com.google.protobuf.ProtocolMessageEnum { *; }
-keepclassmembers class * extends com.google.protobuf.AbstractMessage { *; }

# Unified service classes and message bodies are created from their class objects.
-keepclassmembers class * extends in.dragonbra.javasteam.steam.handlers.steamunifiedmessages.UnifiedService {
    <init>(...);
}
-keepclassmembers class * implements in.dragonbra.javasteam.base.ISteamSerializable { <init>(); }

# Bouncy Castle registers algorithms by class name. Only the ones that JavaSteam uses are kept,
# and the provider skips the ones that are missing.
-keep class org.bouncycastle.jce.provider.BouncyCastleProvider { *; }
-keep class org.bouncycastle.jcajce.provider.asymmetric.RSA { *; }
-keep class org.bouncycastle.jcajce.provider.asymmetric.RSA$* { *; }
-keep class org.bouncycastle.jcajce.provider.asymmetric.rsa.** { *; }
-keep class org.bouncycastle.jcajce.provider.symmetric.AES { *; }
-keep class org.bouncycastle.jcajce.provider.symmetric.AES$* { *; }
-keep class org.bouncycastle.jcajce.provider.digest.SHA1 { *; }
-keep class org.bouncycastle.jcajce.provider.digest.SHA1$* { *; }

# Parts of the libraries that do not exist on Android or are optional.
-dontwarn org.bouncycastle.**
-dontwarn org.slf4j.**
-dontwarn org.tukaani.xz.**
-dontwarn com.github.luben.zstd.**
-dontwarn java.lang.management.**
-dontwarn javax.naming.**
