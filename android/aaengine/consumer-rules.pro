# Regras para o :app (release com R8). Derivadas do proguard-project.txt do OHU.
-keep class com.google.protobuf.** { *; }
-dontwarn com.google.protobuf.**
-keepattributes Signature, InnerClasses, EnclosingMethod, *Annotation*
-keep class com.andrerinas.openheadunit.aap.protocol.proto.** { *; }
-keep interface com.andrerinas.openheadunit.aap.protocol.proto.** { *; }
-keep enum com.andrerinas.openheadunit.aap.protocol.proto.** { *; }
-dontwarn org.conscrypt.**
-keep class org.conscrypt.Conscrypt { *; }
-keep class org.conscrypt.OpenSSLProvider { *; }
# JNI de libusb: nomes de método/classe são resolvidos pelo JNI
-keep class com.andrerinas.openheadunit.connection.usb.UsbNative { *; }
-keep class com.andrerinas.openheadunit.aap.AapSslNative { *; }
# Binder do motor (AIDL)
-keep class br.os308.aaengine.** { *; }
