# Usługa użytkownika Shizuku: proces z uprawnieniami shell tworzy ją po nazwie klasy.
-keep class io.github.jack4b.lekkos.shizuku.RemoteShellService { <init>(...); }
-keep class io.github.jack4b.lekkos.shizuku.IRemoteShell { *; }
-keep class io.github.jack4b.lekkos.shizuku.IRemoteShell$* { *; }

# kotlinx.serialization dostarcza własne reguły w bibliotece; tu chronimy tylko modele rdzenia.
-keepattributes *Annotation*, InnerClasses, SourceFile, LineNumberTable
-keepclassmembers @kotlinx.serialization.Serializable class io.github.jack4b.lekkos.** {
    *** Companion;
    kotlinx.serialization.KSerializer serializer(...);
}
