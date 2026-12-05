# Regras R8/ProGuard do app.
# Media3, Room e Compose já trazem regras próprias (consumer rules).

# Anotações de compilação referenciadas por Guava/Media3 que não existem em tempo de execução.
-dontwarn com.google.errorprone.annotations.**
-dontwarn com.google.j2objc.annotations.**
-dontwarn javax.annotation.**
-dontwarn org.checkerframework.**
-dontwarn org.jspecify.annotations.**
-dontwarn kotlin.annotations.jvm.**

# Mantém nomes das classes de modelo para mensagens de erro legíveis em relatórios.
-keepnames class com.vagabundogames.editor.core.model.** { *; }
