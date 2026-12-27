// Plain Kotlin, shared later with phone, desktop and iOS builds: no Android, java.*, OkHttp or org.json
// in main sources (PortableCodeTest checks). The app plugs in HTTP and secret storage.
plugins {
    id("org.jetbrains.kotlin.jvm")
}

kotlin { jvmToolchain(17) }

dependencies {
    api("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.10.2")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.9.0")
    testImplementation("junit:junit:4.13.2")
}
