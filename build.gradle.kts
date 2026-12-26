plugins {
    id("com.android.library") version "8.7.3"
    id("org.jetbrains.kotlin.android") version "2.1.20"
    id("maven-publish")
}
group = "com.github.dodiya-vivek.android_ads"
version = providers.gradleProperty("LIB_VERSION").getOrElse("1.0.0")
android {
    namespace = "com.messages.adskit"
    compileSdk = 35
    defaultConfig { minSdk = 26 }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    publishing { singleVariant("release") }
}
dependencies {
    api("com.google.android.gms:play-services-ads:24.9.0")
    implementation("com.google.android.ump:user-messaging-platform:3.2.0")
    implementation("com.google.firebase:firebase-config:22.1.2")
}
afterEvaluate {
    publishing {
        publications {
            register<MavenPublication>("release") {
                from(components["release"])
                groupId = project.group.toString()
                artifactId = "ads-kit"
                version = project.version.toString()
            }
        }
    }
}
