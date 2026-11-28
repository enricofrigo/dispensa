plugins {
    alias(libs.plugins.android.library)
}

android {
    namespace = "eu.frigo.dispensa.sync.webdav"
    compileSdk = 36

    defaultConfig {
        minSdk = 27
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }

    testOptions {
        unitTests.all {
            it.systemProperty("webdav.live.test", project.findProperty("webdav.live.test")?.toString() ?: "false")
            it.systemProperty("webdav.live.config", rootProject.file("webdav-integration.properties").absolutePath)
            it.testLogging {
                showStandardStreams = project.findProperty("webdav.live.test")?.toString() == "true"
            }
        }
    }
}

dependencies {
    implementation(project(":dbcore"))

    implementation(libs.okhttp)
    implementation(libs.rxjava)
    implementation(libs.androidx.work.runtime)
    implementation(libs.androidx.preference)
    implementation(libs.guava)
    implementation(libs.converter.gson)

    testImplementation(libs.junit)
    testImplementation(libs.ext.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.mockwebserver)
    androidTestImplementation(libs.ext.junit)
    androidTestImplementation(libs.espresso.core)
}
