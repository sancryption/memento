plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.android)
}

android {
    namespace = "com.memento.workers"
    compileSdk = libs.versions.compileSdk.get().toInt()
    defaultConfig {
        minSdk = libs.versions.minSdk.get().toInt()
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    testOptions {
        unitTests.isReturnDefaultValues = true
    }
}

androidComponents.onVariants { variant ->
    // bcprov and jspecify both ship this Java 9 OSGi descriptor.
    variant.androidTest?.packaging?.resources?.excludes?.add("META-INF/versions/9/OSGI-INF/MANIFEST.MF")
}

dependencies {
    api(project(":core"))
    api(project(":domain"))
    implementation(project(":data"))
    implementation(project(":media"))
    api(libs.androidx.work.runtime.ktx)
    implementation(libs.kotlinx.coroutines.android)
    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
}
