plugins {
    `java-test-fixtures`
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.serialization)
}

kotlin {
    jvmToolchain(libs.versions.jdk.get().toInt())
    compilerOptions.allWarningsAsErrors = true
}

dependencies {
    api(libs.kotlinx.coroutines.core)
    api(libs.kotlinx.serialization.json)

    // Symulowany telefon, wspólny z testami interfejsu w :app.
    testFixturesApi(libs.kotlinx.coroutines.core)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.turbine)
}

tasks.test {
    // Bazy pakietów leżą w zasobach aplikacji, ale ich spójność sprawdzamy tutaj, bez Androida.
    val assets = rootProject.layout.projectDirectory.dir("app/src/main/assets")
    inputs.dir(assets).withPathSensitivity(PathSensitivity.RELATIVE).withPropertyName("catalogs")
    systemProperty("lekkos.assets", assets.asFile.absolutePath)
}

// Moduł JVM nie ma wariantów, a CI i README używają jednej komendy dla całego projektu.
tasks.register("testDebugUnitTest") {
    group = "verification"
    description = "Alias zadania test, żeby ./gradlew testDebugUnitTest obejmował też :core."
    dependsOn(tasks.test)
}
