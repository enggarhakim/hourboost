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

# JavaSteam fills its caches of friends and groups with objects made from their class objects.
# Version 1.0.0 missed this, and every account that has a friend was disconnected after the logon.
-keepclassmembers class * extends in.dragonbra.javasteam.steam.handlers.steamfriends.cache.Account {
    <init>();
}

# JavaSteam finds this class by name, and it names the Bouncy Castle classes as text.
-keep class org.spongycastle.jce.provider.BouncyCastleProvider { *; }
-keep class org.bouncycastle.jcajce.provider.asymmetric.rsa.CipherSpi { *; }
-keep class org.bouncycastle.jcajce.provider.asymmetric.rsa.CipherSpi$NoPadding { *; }
-keep class org.bouncycastle.jcajce.provider.symmetric.AES$ECB { *; }
-keep class org.bouncycastle.jcajce.provider.digest.SHA1$Digest { *; }
-keep class org.bouncycastle.jcajce.provider.digest.SHA1$HashMac { *; }

# Parts of the libraries that do not exist on Android or are optional.
-dontwarn org.bouncycastle.**
-dontwarn org.slf4j.**
-dontwarn org.tukaani.xz.**
-dontwarn com.github.luben.zstd.**
-dontwarn java.lang.management.**
-dontwarn javax.naming.**
