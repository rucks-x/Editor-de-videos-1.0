plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.android)


}

android {
    namespace = "com.vagabundogames.editor.renderer"
    compileSdk = 35

    defaultConfig {
        minSdk = 26
        consumerProguardFiles("consumer-rules.pro")
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    lint {
        disable += "UnsafeOptInUsageError"
        abortOnError = false
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

dependencies {
    api(project(":core"))
    api(project(":effects"))
    api(project(":transitions"))
    api(project(":audio"))
    api(libs.media3.transformer)
    api(libs.media3.effect)
    api(libs.media3.common)
    api(libs.media3.exoplayer)
    implementation(libs.guava)
    implementation(libs.androidx.core.ktx)
    implementation(libs.kotlinx.coroutines.android)
}

dependencies {
    testImplementation(libs.junit)
}
