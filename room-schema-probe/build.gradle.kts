plugins {
    // Reuse the Kotlin plugin already loaded by the root build.
    // Declaring a second explicit version causes Gradle's
    // "already on the classpath with an unknown version" failure.
    kotlin("jvm")
}

dependencies {
    implementation("com.google.devtools.ksp:symbol-processing-api:2.3.12")
}

kotlin {
    jvmToolchain(17)
}
