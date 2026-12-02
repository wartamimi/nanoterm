# sshj and BouncyCastle use reflection to load algorithms by name.
-keep class net.schmizz.** { *; }
-keep class com.hierynomus.** { *; }
-keep class org.bouncycastle.** { *; }
-keep class net.i2p.crypto.eddsa.** { *; }
-dontwarn org.bouncycastle.**
-dontwarn net.schmizz.**
-dontwarn com.hierynomus.**
-dontwarn org.slf4j.**
-dontwarn javax.naming.**
-dontwarn sun.security.x509.**
-dontwarn org.ietf.jgss.**

# JNI entry points of the PTY library.
-keep class com.termux.terminal.JNI { *; }
